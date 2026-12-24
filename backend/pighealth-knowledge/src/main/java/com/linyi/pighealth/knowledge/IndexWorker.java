package com.linyi.pighealth.knowledge;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.linyi.pighealth.system.ApiError;

import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;

@Component
public class IndexWorker {
    private final JdbcTemplate db;
    private final TransactionTemplate tx;
    private final KnowledgeStorage storage;
    private final DocumentProcessingService documents;
    private final ObjectMapper mapper;

    IndexWorker(
            JdbcTemplate db,
            TransactionTemplate tx,
            KnowledgeStorage storage,
            DocumentProcessingService documents,
            ObjectMapper mapper) {
        this.db = db;
        this.tx = tx;
        this.storage = storage;
        this.documents = documents;
        this.mapper = mapper;
    }

    @Bean(defaultCandidate = false)
    static ThreadPoolTaskScheduler ingestionScheduler() {
        var timer = new ThreadPoolTaskScheduler();
        timer.setThreadNamePrefix("ingestion-");
        timer.setWaitForTasksToCompleteOnShutdown(true);
        timer.setAwaitTerminationSeconds(20);
        return timer;
    }

    private record Job(
            UUID id,
            UUID lease,
            UUID farm,
            UUID revision,
            UUID file,
            String extension,
            String digest) {}

    private Job claim() {
        var lost =
                db.queryForList(
                        """
                        select id,worker_id from index_job where state='RUNNING' and lease_until<=clock_timestamp()
                        limit 16 for update skip locked
                        """);
        for (var r : lost) fail((UUID) r.get("id"), (UUID) r.get("worker_id"), "WORKER_LOST");
        var jobs =
                db.query(
                        """
                        with next_job as (select id from index_job where state='QUEUED' and next_run_at<=now()
                        order by next_run_at,id limit 1 for update skip locked)
                        update index_job j set state='RUNNING',worker_id=gen_random_uuid(),stage='FETCH',
                        lease_until=now()+interval '6 minutes',row_version=j.row_version+1
                        from next_job n,document_revision r,knowledge_file f
                        where j.id=n.id and r.id=j.revision_id and f.id=r.original_file_id
                        returning j.id,j.worker_id,j.farm_id,r.id,f.id,f.extension,r.content_digest
                        """,
                        (r, i) ->
                                new Job(
                                        r.getObject(1, UUID.class),
                                        r.getObject(2, UUID.class),
                                        r.getObject(3, UUID.class),
                                        r.getObject(4, UUID.class),
                                        r.getObject(5, UUID.class),
                                        r.getString(6),
                                        r.getString(7)));
        return jobs.isEmpty() ? null : jobs.getFirst();
    }

    private void stage(Job job, String stage) {
        if (db.update(
                        "update index_job set stage=? where id=? and worker_id=? and"
                                + " state='RUNNING' and lease_until>clock_timestamp()",
                        stage,
                        job.id,
                        job.lease)
                != 1) throw new IllegalStateException("LEASE_LOST");
    }

    private void fail(UUID id, UUID lease, String code) {
        int count =
                db.update(
                        """
                        update index_job set state='FAILED',finished_at=clock_timestamp(),row_version=row_version+1,error_code=?,lease_until=null
                        where id=? and worker_id=? and state='RUNNING'
                        """,
                        code,
                        id,
                        lease);
        if (count == 1) finish(id, "FAILED");
    }

    private void finish(UUID job, String status) {
        db.update(
                "update document_revision set status=?,row_version=row_version+1 where id=(select"
                        + " revision_id from index_job where id=?)",
                status,
                job);
        db.update(
                "insert into audit_event(actor,farm_id,action,subject,request_id) select"
                        + " null,farm_id,?,revision_id,gen_random_uuid() from index_job where id=?",
                "INDEX_" + status,
                job);
    }

    @Scheduled(
            scheduler = "ingestionScheduler",
            fixedDelayString = "${pighealth.ingest.interval-ms:1500}",
            initialDelay = 3000)
    public void tick() {
        var job = tx.execute(status -> claim());
        if (job == null) return;
        Path root = null;
        CompletableFuture<Path> processing = null;
        String error = "PROCESS_FAILED";
        try {
            var bytes = storage.original(job.farm, job.file, job.digest);
            root = Files.createTempDirectory("muzhi-" + job.id + "-");
            var source = Files.write(root.resolve("original." + job.extension), bytes);
            stage(job, "PARSE");
            processing = documents.process(source, root.resolve("output"));
            Path output = processing.get(240, TimeUnit.SECONDS);
            stage(job, "VALIDATE");
            error = "INVALID_ARTIFACT";
            var artifacts = ReviewArtifacts.load(mapper, output, job.digest);
            error = "PROCESS_FAILED";
            stage(job, "STORE");
            for (var f : artifacts.files().entrySet())
                storage.put(
                        (job.farm == null ? "public" : job.farm)
                                + "/jobs/"
                                + job.id
                                + "/"
                                + f.getKey(),
                        f.getValue());
            tx.executeWithoutResult(status -> save(job, artifacts));
            return;
        } catch (RejectedExecutionException busy) {
            db.update(
                    "update index_job set state='QUEUED',stage='BACKOFF',next_run_at=now()+interval"
                        + " '30 seconds',worker_id=null,lease_until=null where id=? and worker_id=?"
                        + " and state='RUNNING'",
                    job.id,
                    job.lease);
            return;
        } catch (TimeoutException timeout) {
            error = "TIMEOUT";
        } catch (ApiError ex) {
            error = ex.getMessage();
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            error = "WORKER_LOST";
        } catch (Exception ignored) {
            /* Persist the stage and a safe category, never parser input or server paths. */
        } finally {
            if (root != null) {
                Path temporary = root;
                if (processing == null || processing.isDone()) cleanup(temporary);
                else processing.whenComplete((out, ex) -> cleanup(temporary));
            }
        }
        String category = error;
        tx.executeWithoutResult(status -> fail(job.id, job.lease, category));
    }

    private static void cleanup(Path root) {
        try {
            org.springframework.util.FileSystemUtils.deleteRecursively(root);
        } catch (IOException ex) {
            org.slf4j.LoggerFactory.getLogger(IndexWorker.class)
                    .warn("Index temporary directory cleanup failed");
        }
    }

    private void save(Job job, ReviewArtifacts data) {
        stage(job, "IMPORT");
        db.update(
                "insert into"
                    + " document_artifact(revision_id,job_id,markdown,manifest,report,report_digest)"
                    + " values(?,?,?,?::jsonb,?::jsonb,?)",
                job.revision,
                job.id,
                data.markdown(),
                data.manifest(),
                data.report(),
                data.reportDigest());
        db.batchUpdate(
                """
                insert into knowledge_chunk(revision_id,ordinal,upstream_chunk_id,kind,heading_path,body,embedding_input,input_digest,source_ranges,estimated_tokens)
                values(?,?,?,?,?::jsonb,?,?,?,?::jsonb,?)
                """,
                data.chunks(),
                100,
                (ps, c) -> {
                    ps.setObject(1, job.revision);
                    ps.setInt(2, c.get("ordinal").asInt());
                    ps.setString(3, c.get("id").asText());
                    ps.setString(4, c.get("kind").asText());
                    ps.setString(5, c.get("headingPath").toString());
                    ps.setString(6, c.get("text").asText());
                    ps.setString(7, c.get("embeddingInput").asText());
                    ps.setString(8, c.get("embeddingInputSha256").asText());
                    ps.setString(9, c.get("sourceRanges").toString());
                    ps.setInt(10, c.get("estimatedTokens").asInt());
                });
        db.update(
                "update index_job set"
                    + " state='SUCCEEDED',stage='REVIEW',lease_until=null,finished_at=clock_timestamp(),row_version=row_version+1"
                    + " where id=?",
                job.id);
        finish(job.id, "PENDING_REVIEW");
    }
}
