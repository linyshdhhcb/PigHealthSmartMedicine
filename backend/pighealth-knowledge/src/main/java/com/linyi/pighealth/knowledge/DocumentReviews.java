package com.linyi.pighealth.knowledge;

import static com.linyi.pighealth.system.ApiError.*;

import com.linyi.pighealth.system.Access;
import com.linyi.pighealth.system.ApiError;

import org.springframework.http.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.*;

@Service
@Transactional
public class DocumentReviews {
    record Assignment(UUID reviewerId, OffsetDateTime expiresAt) {}

    record Decision(String decision, String reason, String manifestDigest, String reportDigest) {}

    private final JdbcTemplate db;
    private final KnowledgeService library;
    private final KnowledgeStorage storage;
    private final Access access;

    DocumentReviews(
            JdbcTemplate db, KnowledgeService library, KnowledgeStorage storage, Access access) {
        this.db = db;
        this.library = library;
        this.storage = storage;
        this.access = access;
    }

    private Map<String, Object> one(String sql, Object... args) {
        return db.queryForList(sql, args).stream()
                .findFirst()
                .orElseThrow(() -> new ApiError(404, "NOT_FOUND"));
    }

    public Object reviewers(UUID farm, UUID id) {
        var actor = library.manager(farm, false);
        return db.queryForList(
                """
                select distinct v.account_id as id,v.login_norm as login from qualified_reviewer v join review_snapshot r
                on (r.farm_id is null or r.farm_id=v.farm_id) where r.farm_id is not distinct from ?::uuid and r.revision_id=?
                and v.account_id<>r.submitted_by and v.account_id<>? order by login
                """,
                farm,
                id,
                actor.id());
    }

    public UUID assign(UUID farm, UUID id, Assignment input) {
        var actor = library.manager(farm, true);
        return access.command(
                actor,
                farm,
                input,
                null,
                () -> {
                    var r =
                            one(
                                    """
                                    select s.* from review_snapshot s join document_revision d on d.id=s.revision_id
                                    where s.farm_id is not distinct from ?::uuid and d.id=? for update of d
                                    """,
                                    farm,
                                    id);
                    require(
                            (long) r.get("row_version") == access.version(),
                            412,
                            "VERSION_MISMATCH");
                    require(
                            Set.of("PENDING_REVIEW", "IN_REVIEW", "RETURNED", "ARCHIVED")
                                    .contains(r.get("status")),
                            409,
                            "INVALID_TRANSITION");
                    require(
                            input.expiresAt() != null
                                    && input.expiresAt().isAfter(OffsetDateTime.now()),
                            422,
                            "INVALID_DEADLINE");
                    require(
                            !actor.id().equals(input.reviewerId())
                                    && !r.get("submitted_by").equals(input.reviewerId()),
                            403,
                            "SELF_REVIEW");
                    var grant =
                            one(
                                    "select grant_id from qualified_reviewer where account_id=? and"
                                        + " (?::uuid is null or farm_id=?) order by grant_id limit"
                                        + " 1",
                                    input.reviewerId(),
                                    farm,
                                    farm);
                    db.update(
                            """
                            update work_item set status='CANCELLED',closed_at=now(),row_version=row_version+1 where kind='DOCUMENT_REVIEW' and status='OPEN'
                            and source_id in(select id from review_assignment where revision_id=? and revoked_at is null)
                            """,
                            id);
                    db.update(
                            "update review_assignment set revoked_at=clock_timestamp() where"
                                + " revision_id=? and revoked_at is null",
                            id);
                    var assignment =
                            db.queryForObject(
                                    """
                                    insert into review_assignment(farm_id,revision_id,reviewer_id,grant_id,assigned_by,expires_at,audience,report_digest,manifest_digest)
                                    values(?,?,?,?,?,?,?,?,?) returning id
                                    """,
                                    UUID.class,
                                    farm,
                                    id,
                                    input.reviewerId(),
                                    grant.get("grant_id"),
                                    actor.id(),
                                    input.expiresAt(),
                                    r.get("audience"),
                                    r.get("report_digest"),
                                    r.get("manifest_digest"));
                    db.update(
                            "update document_revision set"
                                + " status='IN_REVIEW',row_version=row_version+1 where id=?",
                            id);
                    db.update(
                            "insert into"
                                + " work_item(space,farm_id,kind,source_id,title,assignee,due_at)"
                                + " values(?,?,'DOCUMENT_REVIEW',?,?,?,?)",
                            farm == null ? "PERSONAL" : "FARM",
                            farm,
                            assignment,
                            farm == null ? "公共文档专业复核" : "私有文档专业复核",
                            input.reviewerId(),
                            input.expiresAt());
                    return assignment;
                });
    }

    private static final String MINE =
            """
            select q.id,q.title,q.source_key as "sourceKey",q.revision,q.audience,q.expires_at as "expiresAt",q.farm_id as "farmId",
            q.revision_id as "revisionId",q.manifest_digest as "manifestDigest",q.report_digest as "reportDigest",
            q.original_file_id as "fileId",q.content_digest as digest,q.extension,w.row_version as "rowVersion"
            from authorized_review q join work_item w on w.kind='DOCUMENT_REVIEW' and w.source_id=q.id and w.status='OPEN'
            where q.reviewer_id=? and (q.farm_id is null or q.farm_id=?)
            """;

    public Object mine() {
        var u = access.current();
        access.requireWeb(u);
        return db.queryForList(MINE + " order by q.expires_at", u.id(), u.spaceId());
    }

    private Map<String, Object> assigned(Access.User u, UUID id) {
        return one(MINE + " and q.id=?", u.id(), u.spaceId(), id);
    }

    public Object materials(UUID id) {
        var u = access.current();
        access.requireWeb(u);
        var row = assigned(u, id);
        row.putAll(
                one(
                        "select markdown,report::text as report from document_artifact where"
                            + " revision_id=?",
                        row.get("revisionId")));
        row.put(
                "chunks",
                db.queryForList(
                        "select ordinal,kind,body,source_ranges::text as ranges from"
                            + " knowledge_chunk where revision_id=? order by ordinal",
                        row.get("revisionId")));
        access.audit(u, (UUID) row.get("farmId"), "READ_REVIEW", id, null);
        return row;
    }

    public ResponseEntity<byte[]> original(UUID id) {
        var u = access.current();
        access.requireWeb(u);
        var q = assigned(u, id);
        var farm = (UUID) q.get("farmId");
        var bytes = storage.original(farm, (UUID) q.get("fileId"), (String) q.get("digest"));
        access.audit(u, farm, "DOWNLOAD_REVIEW", id, null);
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .contentType(MediaType.APPLICATION_OCTET_STREAM)
                .header(
                        "Content-Disposition",
                        "attachment; filename=\"" + id + "." + q.get("extension") + "\"")
                .body(bytes);
    }

    public UUID decide(UUID id, Decision input) {
        var u = access.current();
        access.requireWeb(u);
        var row =
                one(
                        "select farm_id,revision_id from review_assignment where id=? and"
                            + " reviewer_id=? and (farm_id is null or farm_id=?)",
                        id,
                        u.id(),
                        u.spaceId());
        UUID farm = (UUID) row.get("farm_id");
        if (farm != null) access.farm(farm, true);
        return access.command(
                u,
                farm,
                input,
                null,
                () -> {
                    one(
                            "select id from document_revision where id=? for update",
                            row.get("revision_id"));
                    var q = assigned(u, id);
                    require(
                            access.version() == (long) q.get("rowVersion"),
                            412,
                            "VERSION_MISMATCH");
                    require(
                            q.get("manifestDigest").equals(input.manifestDigest())
                                    && q.get("reportDigest").equals(input.reportDigest()),
                            409,
                            "REVIEW_CHANGED");
                    String decision = field(input.decision(), 16);
                    require(
                            Set.of("APPROVE", "RETURN").contains(decision),
                            422,
                            "INVALID_DECISION");
                    var review =
                            db.queryForObject(
                                    "insert into"
                                        + " document_review(assignment_id,revision_id,decision,reason)"
                                        + " values(?,?,?,?) returning id",
                                    UUID.class,
                                    id,
                                    q.get("revisionId"),
                                    decision,
                                    field(input.reason(), 1000));
                    db.update(
                            "update document_revision set status=?,row_version=row_version+1 where"
                                + " id=?",
                            decision.equals("APPROVE") ? "APPROVED" : "RETURNED",
                            q.get("revisionId"));
                    db.update(
                            "update work_item set"
                                + " status='DONE',closed_at=now(),row_version=row_version+1 where"
                                + " kind='DOCUMENT_REVIEW' and source_id=?",
                            id);
                    return review;
                });
    }
}
