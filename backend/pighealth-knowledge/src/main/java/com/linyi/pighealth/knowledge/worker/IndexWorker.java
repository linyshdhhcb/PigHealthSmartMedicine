package com.linyi.pighealth.knowledge.worker;

import com.linyi.pighealth.knowledge.model.ReviewArtifacts;
import com.linyi.pighealth.knowledge.service.DocumentProcessingService;
import com.linyi.pighealth.knowledge.storage.KnowledgeFormats;
import com.linyi.pighealth.knowledge.storage.KnowledgeStorage;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.linyi.pighealth.system.exception.ApiError;

import org.springframework.context.annotation.Bean;
import com.linyi.pighealth.knowledge.mapper.IndexWorkerMapper;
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
    private final IndexWorkerMapper persistence;
    private final TransactionTemplate tx;
    private final KnowledgeStorage storage;
    private final DocumentProcessingService documents;
    private final ObjectMapper mapper;

    public IndexWorker(
            IndexWorkerMapper persistence,
            TransactionTemplate tx,
            KnowledgeStorage storage,
            DocumentProcessingService documents,
            ObjectMapper mapper) {
        this.persistence = persistence;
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
                persistence.findLostJobs();
        for (var r : lost) fail((UUID) r.get("id"), (UUID) r.get("worker_id"), "WORKER_LOST");
        var jobs =
                persistence.claimJob();
        if (jobs.isEmpty()) return null;
        var r = jobs.getFirst();
        return new Job((UUID) r.get("id"), (UUID) r.get("worker_id"), (UUID) r.get("farm_id"),
                (UUID) r.get("revision_id"), (UUID) r.get("file_id"), (String) r.get("extension"),
                (String) r.get("content_digest"));
    }

    private void stage(Job job, String stage) {
        if (persistence.updateStage(stage, job.id, job.lease)
                != 1) throw new IllegalStateException("LEASE_LOST");
    }

    private void fail(UUID id, UUID lease, String code) {
        int count =
                persistence.failJob(code, id, lease);
        if (count == 1) finish(id, "FAILED");
    }

    private void finish(UUID job, String status) {
        persistence.finishRevision(status, job);
        persistence.insertAudit("INDEX_" + status, job);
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
            var extension = KnowledgeFormats.format(job.extension).extension();
            var source = Files.write(root.resolve("original." + extension), bytes, StandardOpenOption.CREATE_NEW);
            stage(job, "PARSE");
            Path outputRoot = root.resolve("output");
            processing = documents.process(source, outputRoot);
            Path output = processing.get(240, TimeUnit.SECONDS);
            stage(job, "VALIDATE");
            error = "INVALID_ARTIFACT";
            var artifacts = ReviewArtifacts.load(mapper, outputRoot, output, job.digest);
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
            persistence.requeueBusy(job.id, job.lease);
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
        persistence.insertArtifact(job.revision, job.id, data.markdown(), data.manifest(), data.report(), data.reportDigest());
        var chunks = new ArrayList<IndexWorkerMapper.ChunkRow>();
        for (var c : data.chunks()) {
            chunks.add(new IndexWorkerMapper.ChunkRow(c.get("ordinal").asInt(), c.get("id").asText(),
                    c.get("kind").asText(), c.get("headingPath").toString(), c.get("text").asText(),
                    c.get("embeddingInput").asText(), c.get("embeddingInputSha256").asText(),
                    c.get("sourceRanges").toString(), c.get("estimatedTokens").asInt()));
        }
        for (int i = 0; i < chunks.size(); i += 100)
            persistence.insertChunks(job.revision, chunks.subList(i, Math.min(i + 100, chunks.size())));
        persistence.succeedJob(job.id);
        finish(job.id, "PENDING_REVIEW");
    }
}
