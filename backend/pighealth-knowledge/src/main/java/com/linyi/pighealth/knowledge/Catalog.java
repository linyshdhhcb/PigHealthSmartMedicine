package com.linyi.pighealth.knowledge;

import static com.linyi.pighealth.system.ApiError.*;

import com.linyi.pighealth.system.Access;
import com.linyi.pighealth.system.ApiError;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.*;

@Service
@Transactional
public class Catalog {
    record Citation(UUID buildId, UUID chunkId) {}

    record Input(
            String kind,
            String code,
            String category,
            String title,
            String aliases,
            String summary,
            String cautions,
            UUID reviewerId,
            OffsetDateTime expiresAt,
            List<Citation> evidence) {}

    record Decision(String decision, String reason) {}

    private final JdbcTemplate db;
    private final Access access;

    Catalog(JdbcTemplate db, Access access) {
        this.db = db;
        this.access = access;
    }

    private static final String SUMMARY =
            """
            select r.id,r.entry_id as "entryId",r.kind,r.code,r.title,r.category,r.revision,r.status,r.valid,
            case when r.valid then r.aliases end as aliases
            """;
    private static final String CONTENT =
            """
            ,case when r.valid then r.summary end as summary,case when r.valid then r.cautions end as cautions,
            case when r.valid then (select jsonb_agg(jsonb_build_object('sourceKey',o.source_key,'title',o.title,
            'revision',o.revision,'revisionId',o.revision_id,'buildId',o.build_id,'chunkId',o.chunk_id,
            'ordinal',o.ordinal,'ranges',o.source_ranges,'body',o.body) order by o.source_key,o.ordinal)::text
            from catalog_evidence b join catalog_origin o on o.build_id=b.build_id and o.chunk_id=b.chunk_id
            where b.catalog_id=r.id) end as evidence
            """;

    private Map<String, Object> one(String sql, Object... args) {
        return db.queryForList(sql, args).stream()
                .findFirst()
                .orElseThrow(() -> new ApiError(404, "NOT_FOUND"));
    }

    public Object list(UUID farm, String kind, UUID id) {
        if (farm == null) {
            access.platform();
            return db.queryForList(
                    SUMMARY
                            + CONTENT
                            + """
                            ,r.row_version as "rowVersion",a.login_norm reviewer,r.expires_at as "expiresAt",r.review_reason as "reviewReason",r.change_reason as "changeReason",
                            r.summary as "editorSummary",r.cautions as "editorCautions",r.aliases as "editorAliases"
                            from catalog_state r join account a on a.id=r.reviewer_id order by r.created_at desc
                            """);
        }
        var user = access.farm(farm, false).user();
        var from = " from catalog_state r where r.status='PUBLISHED' and r.kind=?";
        if (id == null)
            return db.queryForList(SUMMARY + from + " order by r.category,r.title,r.id", kind);
        var detail = one(SUMMARY + CONTENT + from + " and r.id=?", kind, id);
        access.audit(user, farm, "READ_CATALOG", id, null);
        return detail;
    }

    public Object reviewers() {
        var admin = access.platform();
        return db.queryForList(
                "select distinct account_id id,login_norm login from qualified_reviewer where"
                    + " account_id<>? order by login",
                admin.id());
    }

    public Object evidence(String query) {
        access.platform();
        String term = field(query, 240);
        return db.queryForList(
                """
                select title,source_key as "sourceKey",revision,ordinal,body,source_ranges::text as ranges,build_id as "buildId",chunk_id as "chunkId"
                from catalog_origin where strpos(lower(title||' '||source_key||' '||body),lower(?))>0
                order by title,revision,ordinal,chunk_id limit 30
                """,
                term);
    }

    public Object tasks() {
        var user = access.current();
        access.requireWeb(user);
        return db.queryForList(
                SUMMARY
                        + CONTENT
                        + """
                        ,r.row_version as "rowVersion",r.expires_at as "expiresAt"
                        from active_catalog_review r where r.reviewer_id=? order by r.expires_at
                        """,
                user.id());
    }

    public UUID submit(UUID entry, Input input) {
        var admin = access.platform();
        return access.command(
                admin,
                null,
                input,
                null,
                () -> {
                    String kind = code(input.kind()), code = code(input.code());
                    require(Set.of("DISEASE", "MEDICINE").contains(kind), 422, "INVALID_CODE");
                    require(!admin.id().equals(input.reviewerId()), 403, "SELF_REVIEW");
                    require(
                            input.expiresAt() != null
                                    && input.expiresAt().isAfter(OffsetDateTime.now()),
                            422,
                            "INVALID_DEADLINE");
                    var grant =
                            one(
                                    "select grant_id from qualified_reviewer where account_id=?"
                                        + " order by grant_id",
                                    input.reviewerId());
                    require(
                            input.evidence() != null
                                    && !input.evidence().isEmpty()
                                    && input.evidence().size() <= 10
                                    && !input.evidence().contains(null),
                            422,
                            "EVIDENCE_REQUIRED");
                    UUID owner = entry;
                    int revision = 1;
                    if (owner == null) {
                        owner =
                                db.queryForObject(
                                        "insert into catalog_entry(kind,code) values(?,?) returning"
                                            + " id",
                                        UUID.class,
                                        kind,
                                        code);
                    } else {
                        one(
                                "select id from catalog_entry where id=? and kind=? and code=? for"
                                    + " update",
                                owner,
                                kind,
                                code);
                        var latest =
                                one(
                                        "select revision from catalog_revision where entry_id=?"
                                            + " order by revision desc limit 1",
                                        owner);
                        revision = (int) latest.get("revision") + 1;
                        require(access.version() == revision - 1, 412, "VERSION_MISMATCH");
                        db.update(
                                """
                                update work_item set status='CANCELLED',closed_at=clock_timestamp(),row_version=row_version+1
                                where kind='CATALOG_REVIEW' and status='OPEN' and source_id in(select id from catalog_revision where entry_id=?)
                                """,
                                owner);
                        db.update(
                                "update catalog_revision set"
                                    + " status='ARCHIVED',row_version=row_version+1 where"
                                    + " entry_id=? and status in ('IN_REVIEW','APPROVED')",
                                owner);
                    }
                    UUID category =
                            db.queryForObject(
                                    """
                                    insert into catalog_category(kind,name) values(?,?) on conflict(kind,name) do update set name=excluded.name returning id
                                    """,
                                    UUID.class,
                                    kind,
                                    field(input.category(), 60));
                    UUID id =
                            db.queryForObject(
                                    """
                                    insert into catalog_revision(kind,entry_id,revision,category_id,title,aliases,summary,cautions,submitted_by,reviewer_id,grant_id,expires_at)
                                    values(?,?,?,?,?,?,?,?,?,?,?,?) returning id
                                    """,
                                    UUID.class,
                                    kind,
                                    owner,
                                    revision,
                                    category,
                                    field(input.title(), 120),
                                    input.aliases() == null || input.aliases().isBlank()
                                            ? ""
                                            : field(input.aliases(), 240),
                                    field(input.summary(), 2000),
                                    field(input.cautions(), 1000),
                                    admin.id(),
                                    input.reviewerId(),
                                    grant.get("grant_id"),
                                    input.expiresAt());
                    for (var c : input.evidence())
                        require(
                                db.update(
                                                """
                                                insert into catalog_evidence(catalog_id,revision_id,build_id,chunk_id)
                                                select ?,revision_id,build_id,chunk_id from catalog_origin where build_id=? and chunk_id=?
                                                """,
                                                id,
                                                c.buildId(),
                                                c.chunkId())
                                        == 1,
                                409,
                                "EVIDENCE_CHANGED");
                    db.update(
                            """
                            insert into work_item(space,kind,source_id,title,assignee,due_at) values('PERSONAL','CATALOG_REVIEW',?,'公共目录专业复核',?,?)
                            """,
                            id,
                            input.reviewerId(),
                            input.expiresAt());
                    return id;
                });
    }

    public UUID change(UUID id, String action, Decision input) {
        boolean review = action.equals("review");
        var actor = review ? access.current() : access.platform();
        access.requireWeb(actor);
        String reason = field(input.reason(), review ? 1000 : 240);
        return access.command(
                actor,
                null,
                input,
                reason,
                () -> {
                    var entry =
                            one(
                                            "select e.id from catalog_entry e join catalog_revision"
                                                + " r on r.entry_id=e.id where r.id=? for update of"
                                                + " e",
                                            id)
                                    .get("id");
                    var row =
                            one(
                                    "select status,row_version from catalog_revision where id=? for"
                                        + " update",
                                    id);
                    require(
                            access.version() == (long) row.get("row_version"),
                            412,
                            "VERSION_MISMATCH");
                    if (review) {
                        one(
                                "select id from active_catalog_review where id=? and reviewer_id=?",
                                id,
                                actor.id());
                        String decision = code(input.decision());
                        require(
                                Set.of("APPROVE", "RETURN").contains(decision),
                                422,
                                "INVALID_DECISION");
                        db.update(
                                "update catalog_revision set"
                                    + " status=?,review_reason=?,row_version=row_version+1 where"
                                    + " id=?",
                                decision.equals("APPROVE") ? "APPROVED" : "RETURNED",
                                reason,
                                id);
                        db.update(
                                "update work_item set"
                                    + " status='DONE',closed_at=clock_timestamp(),row_version=row_version+1"
                                    + " where kind='CATALOG_REVIEW' and source_id=?",
                                id);
                    } else if (action.equals("publish")) {
                        require("APPROVED".equals(row.get("status")), 409, "INVALID_TRANSITION");
                        db.queryForList(
                                """
                                select s.id from knowledge_source s join document_revision d on d.source_id=s.id
                                join catalog_evidence b on b.revision_id=d.id where b.catalog_id=? order by s.id for share of s
                                """,
                                id);
                        require(
                                Boolean.TRUE.equals(
                                        one("select valid from catalog_state where id=?", id)
                                                .get("valid")),
                                409,
                                "EVIDENCE_CHANGED");
                        db.update(
                                "update catalog_revision set"
                                    + " status='ARCHIVED',row_version=row_version+1 where"
                                    + " entry_id=? and status='PUBLISHED'",
                                entry);
                        db.update(
                                "update catalog_revision set"
                                    + " status='PUBLISHED',change_reason=?,row_version=row_version+1"
                                    + " where id=?",
                                reason,
                                id);
                    } else {
                        require("PUBLISHED".equals(row.get("status")), 409, "INVALID_TRANSITION");
                        db.update(
                                "update catalog_revision set"
                                    + " status='WITHDRAWN',change_reason=?,row_version=row_version+1"
                                    + " where id=?",
                                reason,
                                id);
                    }
                    return id;
                });
    }
}
