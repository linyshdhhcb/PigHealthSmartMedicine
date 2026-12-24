package com.linyi.pighealth.knowledge;

import static com.linyi.pighealth.system.ApiError.*;

import com.linyi.pighealth.system.Access;
import com.linyi.pighealth.system.ApiError;

import org.springframework.http.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.util.*;

@Service
@Transactional
public class KnowledgeService {
    record Base(String code, String title, String audience) {}

    record Revision(UUID fileId, String sourceKey, String title) {}

    private final Access access;
    private final JdbcTemplate db;
    private final KnowledgeStorage storage;

    KnowledgeService(Access access, JdbcTemplate db, KnowledgeStorage storage) {
        this.access = access;
        this.db = db;
        this.storage = storage;
    }

    Access.User manager(UUID farm, boolean write) {
        if (farm == null) return access.platform();
        var scope = access.farm(farm, write);
        access.requireWeb(scope.user());
        scope.manage();
        return scope.user();
    }

    private Map<String, Object> one(String sql, Object... args) {
        return db.queryForList(sql, args).stream()
                .findFirst()
                .orElseThrow(() -> new ApiError(404, "NOT_FOUND"));
    }

    public Object upload(UUID farm, MultipartFile file) throws java.io.IOException {
        var actor = manager(farm, true);
        var bytes = file.getBytes();
        var ext = KnowledgeStorage.check(file.getOriginalFilename(), bytes);
        String digest = KnowledgeStorage.digest(bytes);
        var id =
                access.command(
                        actor,
                        farm,
                        digest + ext,
                        null,
                        () -> {
                            UUID key = UUID.randomUUID();
                            storage.put(KnowledgeStorage.key(farm, key), bytes);
                            db.update(
                                    "insert into"
                                        + " knowledge_file(id,farm_id,owner_id,digest,size_bytes,extension)"
                                        + " values(?,?,?,?,?,?)",
                                    key,
                                    farm,
                                    actor.id(),
                                    digest,
                                    bytes.length,
                                    ext);
                            return key;
                        });
        return Map.of("id", id, "digest", digest, "sizeBytes", bytes.length);
    }

    public ResponseEntity<byte[]> download(UUID farm, UUID id) {
        var user = manager(farm, false);
        var file =
                one(
                        "select extension,digest from knowledge_file where farm_id is not distinct"
                                + " from ?::uuid and id=?",
                        farm,
                        id);
        var bytes = storage.original(farm, id, (String) file.get("digest"));
        access.audit(user, farm, "DOWNLOAD_KNOWLEDGE_FILE", id, null);
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_OCTET_STREAM)
                .header("X-Content-Type-Options", "nosniff")
                .header(
                        "Content-Disposition",
                        "attachment; filename=\"" + id + "." + file.get("extension") + "\"")
                .body(bytes);
    }

    public Object bases(UUID farm) {
        manager(farm, false);
        return db.queryForList(
                """
                select b.id,b.code,b.title,b.audience,b.created_at as "createdAt",
                (select count(*) from knowledge_source s where s.base_id=b.id) as "sourceCount"
                from knowledge_base b where b.farm_id is not distinct from ?::uuid order by b.created_at desc
                """,
                farm);
    }

    public UUID create(UUID farm, Base input) {
        var actor = manager(farm, true);
        return access.command(
                actor,
                farm,
                input,
                null,
                () -> {
                    require(
                            Set.of("ALL", "VET").contains(field(input.audience(), 12)),
                            422,
                            "INVALID_AUDIENCE");
                    return db.queryForObject(
                            "insert into knowledge_base(farm_id,code,title,audience,created_by)"
                                    + " values(?,?,?,?,?) returning id",
                            UUID.class,
                            farm,
                            code(input.code()),
                            field(input.title(), 120),
                            input.audience(),
                            actor.id());
                });
    }

    private static final String JOB =
            """
                       select j.id as "jobId",j.revision_id as "revisionId",j.stage,j.state,j.attempt,j.error_code as "errorCode",
                       j.row_version as "rowVersion",j.state='FAILED' and j.error_code in ('STORAGE_OFFLINE','WORKER_LOST','TIMEOUT','PROCESS_FAILED','FARM_FROZEN') and not exists(select from index_job later where later.revision_id=j.revision_id and later.attempt>j.attempt) as retryable,
                       j.created_at as "createdAt",j.finished_at as "finishedAt",s.source_key as "sourceKey",r.revision,r.title,
                       r.row_version as "revisionVersion",s.id as "sourceId",s.visibility_epoch as "sourceVersion",
            live.build_id as "activeBuildId",online.embedding_profile_id as "activeEmbeddingId",
            candidate.id as "candidateId",candidate.embedding_profile_id as "candidateEmbeddingId",
            exists(select from publication_event pe where pe.revision_id=r.id and pe.action in ('PUBLISH','ROLLBACK')) as historical,
            (select a.login_norm from review_assignment q join account a on a.id=q.reviewer_id where q.revision_id=r.id and q.revoked_at is null) as reviewer,
            (select d.reason from document_review d join review_assignment q on q.id=d.assignment_id where q.revision_id=r.id and q.revoked_at is null) as "reviewReason",
            r.status,r.content_digest as digest,r.original_file_id as "fileId",r.extraction_profile as profile,a.login_norm as submitter
                       from index_job j join document_revision r on r.id=j.revision_id join knowledge_source s on s.id=r.source_id
                       join account a on a.id=r.submitted_by
            left join active_publication live on live.source_id=s.id
            left join index_build online on online.id=live.build_id
            left join lateral (
              select b.id,b.embedding_profile_id from index_build b join document_review d on d.id=b.review_id join review_assignment q on q.id=d.assignment_id
              where b.revision_id=r.id and q.revoked_at is null and b.status='PASSED' and b.id is distinct from live.build_id
              and not exists(select from index_build newer where newer.revision_id=b.revision_id and newer.generation>b.generation)
              order by b.generation desc limit 1
            ) candidate on true where j.farm_id is not distinct from ?::uuid
            """;

    public Object revisions(UUID farm, UUID base) {
        manager(farm, false);
        one(
                "select id from knowledge_base where id=? and farm_id is not distinct from ?::uuid",
                base,
                farm);
        return db.queryForList(
                JOB
                        + """
                        and s.base_id=? and not exists(select from index_job j2 where j2.revision_id=j.revision_id and j2.attempt>j.attempt)
                        order by r.created_at desc,r.revision desc,r.id
                        """,
                farm,
                base);
    }

    private Object receipt(UUID farm, UUID job) {
        var row = one(JOB + " and j.id=?", farm, job);
        row.put(
                "statusUrl",
                "/api/v1/" + (farm == null ? "platform" : "farms/" + farm) + "/index-jobs/" + job);
        return row;
    }

    public Object register(UUID farm, UUID base, Revision input) {
        var actor = manager(farm, true);
        var job =
                access.command(
                        actor,
                        farm,
                        input,
                        null,
                        () -> {
                            one(
                                    "select id from knowledge_base where id=? and farm_id is not"
                                            + " distinct from ?::uuid for update",
                                    base,
                                    farm);
                            var f =
                                    one(
                                            "select digest,extension from knowledge_file where id=?"
                                                + " and farm_id is not distinct from ?::uuid and"
                                                + " owner_id=?",
                                            input.fileId(),
                                            farm,
                                            actor.id());
                            var source =
                                    db.queryForObject(
                                            """
                                            insert into knowledge_source(farm_id,base_id,source_key) values(?,?,?)
                                            on conflict(base_id,source_key) do update set source_key=excluded.source_key returning id
                                            """,
                                            UUID.class,
                                            farm,
                                            base,
                                            field(input.sourceKey(), 120));
                            var profile = "jdocindex-0.1.1/default/" + f.get("extension");
                            var existing =
                                    db.queryForList(
                                            """
                                            select j.id from document_revision r join index_job j on j.revision_id=r.id
                                            where r.source_id=? and r.content_digest=? and r.extraction_profile=? order by j.attempt desc limit 1
                                            """,
                                            UUID.class,
                                            source,
                                            f.get("digest"),
                                            profile);
                            if (!existing.isEmpty()) return existing.getFirst();
                            capacity();
                            UUID revision =
                                    db.queryForObject(
                                            """
                                            insert into document_revision(farm_id,source_id,revision,title,original_file_id,content_digest,extraction_profile,submitted_by)
                                            values(?,?,(select coalesce(max(revision),0)+1 from document_revision where source_id=?),?,?,?,?,?) returning id
                                            """,
                                            UUID.class,
                                            farm,
                                            source,
                                            source,
                                            field(input.title(), 160),
                                            input.fileId(),
                                            f.get("digest"),
                                            profile,
                                            actor.id());
                            return db.queryForObject(
                                    "insert into index_job(farm_id,revision_id) values(?,?)"
                                            + " returning id",
                                    UUID.class,
                                    farm,
                                    revision);
                        });
        return receipt(farm, job);
    }

    private void capacity() {
        db.queryForList("select pg_advisory_xact_lock(83217,19)");
        require(
                db.queryForObject(
                        "select count(*)<16 from index_job where state='QUEUED'", Boolean.class),
                429,
                "INDEX_BUSY");
    }

    public Object job(UUID farm, UUID id) {
        manager(farm, false);
        var row = one(JOB + " and j.id=?", farm, id);
        var revision = row.get("revisionId");
        row.put(
                "history",
                db.queryForList(
                        "select attempt,state,stage,error_code as \"errorCode\" from index_job"
                                + " where revision_id=? order by attempt",
                        revision));
        if ("SUCCEEDED".equals(row.get("state"))) {
            row.putAll(
                    one(
                            "select markdown,report::text as report,report_digest as"
                                    + " \"reportDigest\" from document_artifact where job_id=?",
                            id));
            row.put(
                    "chunks",
                    db.queryForList(
                            """
                            select ordinal,body,kind,source_ranges::text as ranges,estimated_tokens as tokens
                            from knowledge_chunk where revision_id=? order by ordinal
                            """,
                            revision));
        }
        return row;
    }

    public Object retry(UUID farm, UUID id) {
        var actor = manager(farm, true);
        return receipt(
                farm,
                access.command(
                        actor,
                        farm,
                        id,
                        null,
                        () -> {
                            var j = one(JOB + " and j.id=? for update of j", farm, id);
                            require(
                                    (long) j.get("rowVersion") == access.version(),
                                    412,
                                    "VERSION_MISMATCH");
                            require((boolean) j.get("retryable"), 409, "NOT_RETRYABLE");
                            capacity();
                            db.update(
                                    "update document_revision set"
                                            + " status='PROCESSING',row_version=row_version+1 where"
                                            + " id=?",
                                    j.get("revisionId"));
                            return db.queryForObject(
                                    "insert into index_job(farm_id,revision_id,attempt)"
                                            + " values(?,?,?) returning id",
                                    UUID.class,
                                    farm,
                                    j.get("revisionId"),
                                    (int) j.get("attempt") + 1);
                        }));
    }
}
