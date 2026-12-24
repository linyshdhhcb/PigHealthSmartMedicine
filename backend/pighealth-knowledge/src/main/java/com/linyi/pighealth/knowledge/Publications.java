package com.linyi.pighealth.knowledge;

import static com.linyi.pighealth.system.ApiError.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.linyi.pighealth.system.Access;
import com.linyi.pighealth.system.ApiError;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

@Service
@Transactional
public class Publications {
    record Probe(UUID revisionId, String query, Integer expectedOrdinal, UUID embeddingProfileId) {}

    record Change(
            UUID revisionId,
            UUID buildId,
            UUID expectedActiveBuildId,
            String reason,
            boolean wholeSource) {}

    private final KnowledgeService library;
    private final Access access;
    private final JdbcTemplate db;
    private final ObjectMapper mapper;
    private final ObjectProvider<KnowledgeModels> models;

    Publications(
            KnowledgeService library,
            Access access,
            JdbcTemplate db,
            ObjectMapper mapper,
            ObjectProvider<KnowledgeModels> models) {
        this.library = library;
        this.access = access;
        this.db = db;
        this.mapper = mapper;
        this.models = models;
    }

    private Map<String, Object> one(String sql, Object... args) {
        return db.queryForList(sql, args).stream()
                .findFirst()
                .orElseThrow(() -> new ApiError(404, "NOT_FOUND"));
    }

    public Object history(UUID farm, UUID source) {
        library.manager(farm, false);
        return db.queryForList(
                """
                select e.action,e.reason,a.login_norm as actor,r.revision,e.created_at as "createdAt",e.old_build_id as "oldBuildId",e.new_build_id as "newBuildId"
                from publication_event e join document_revision r on r.id=e.revision_id join account a on a.id=e.actor_id
                where e.source_id=? and r.farm_id is not distinct from ?::uuid order by e.created_at desc
                """,
                source,
                farm);
    }

    private static final String REVIEW =
            """
            select s.*,d.id as review_id from review_snapshot s join review_assignment q on q.revision_id=s.revision_id
            join document_review d on d.assignment_id=q.id
            where d.decision='APPROVE' and q.revoked_at is null and q.audience=s.audience
            and q.manifest_digest=s.manifest_digest and q.report_digest=s.report_digest and q.reviewer_id<>s.submitted_by
            and (s.status='APPROVED' or (s.status='PUBLISHED' and exists(
                select from published_knowledge pk where pk.revision_id=s.revision_id)))
            and s.farm_id is not distinct from ?::uuid and s.revision_id=?
            """;

    public Object test(UUID farm, Probe input) {
        var actor = library.manager(farm, true);
        String query = field(input.query(), 240);
        if (input.revisionId() == null) return live(farm, query, true);
        UUID build =
                access.command(
                        actor,
                        farm,
                        input,
                        null,
                        () -> {
                            var snapshot = one(REVIEW, farm, input.revisionId());
                            UUID source = (UUID) snapshot.get("source_id");
                            one("select id from knowledge_source where id=? for update", source);
                            one(
                                    "select id from document_revision where id=? for update",
                                    input.revisionId());
                            snapshot = one(REVIEW, farm, input.revisionId());
                            require(
                                    (long) snapshot.get("row_version") == access.version(),
                                    412,
                                    "VERSION_MISMATCH");
                            var chunks =
                                    db.queryForList(
                                            """
                                            select c.id,c.ordinal,c.embedding_input,c.input_digest from knowledge_chunk c join document_artifact a on a.revision_id=c.revision_id
                                            where c.revision_id=? and c.input_digest=encode(sha256(convert_to(c.embedding_input,'UTF8')),'hex')
                                            and a.manifest->'chunks'->c.ordinal->>'textSha256'=encode(sha256(convert_to(c.body,'UTF8')),'hex')
                                            and a.manifest->'chunks'->c.ordinal->>'embeddingInputSha256'=c.input_digest
                                            order by c.ordinal
                                            """,
                                            input.revisionId());
                            int count =
                                    db.queryForObject(
                                            "select jsonb_array_length(manifest->'chunks') from"
                                                    + " document_artifact where revision_id=?",
                                            Integer.class,
                                            input.revisionId());
                            require(count > 0 && chunks.size() == count, 409, "BUILD_INVALID");
                            require(
                                    input.expectedOrdinal() != null
                                            && input.expectedOrdinal() >= 0
                                            && input.expectedOrdinal() < count,
                                    422,
                                    "INVALID_ORDINAL");
                            UUID profile = input.embeddingProfileId();
                            UUID id =
                                    db.queryForObject(
                                            """
                                            insert into index_build(source_id,revision_id,review_id,generation,profile,expected_count,status,created_by,embedding_profile_id)
                                            values(?,?,?,(select coalesce(max(generation),0)+1 from index_build where source_id=?),?,?,'CANDIDATE',?,?) returning id
                                            """,
                                            UUID.class,
                                            source,
                                            input.revisionId(),
                                            snapshot.get("review_id"),
                                            source,
                                            profile == null ? "keyword-v1" : "hybrid-v1",
                                            count,
                                            actor.id(),
                                            profile);
                            String vector =
                                    profile == null
                                            ? null
                                            : index(
                                                    farm,
                                                    id,
                                                    profile,
                                                    input.revisionId(),
                                                    query,
                                                    chunks);
                            var matches =
                                    db.queryForList(
                                            """
                                            select c.ordinal,c.body,c.source_ranges::text as ranges,
                                            (strpos(lower(c.body),lower(?))>0) as literal,1-(e.embedding <=> ?::vector) as similarity
                                            from knowledge_chunk c left join chunk_embedding e on e.chunk_id=c.id and e.build_id=?
                                            where c.revision_id=? and (strpos(lower(c.body),lower(?))>0 or e.embedding is not null)
                                            order by literal desc,similarity desc nulls last,c.ordinal limit 5
                                            """,
                                            query,
                                            vector,
                                            id,
                                            input.revisionId(),
                                            query);
                            boolean passed =
                                    matches.stream()
                                            .anyMatch(
                                                    m ->
                                                            input.expectedOrdinal()
                                                                            .equals(
                                                                                    m.get(
                                                                                            "ordinal"))
                                                                    && ((boolean) m.get("literal")
                                                                            || m.get("similarity")
                                                                                            instanceof
                                                                                            Number n
                                                                                    && n
                                                                                                    .doubleValue()
                                                                                            > 0.0));
                            db.update(
                                    "insert into"
                                        + " retrieval_probe(build_id,actor_id,query_text,expected_ordinal,matches,passed)"
                                        + " values(?,?,?,?,?::jsonb,?)",
                                    id,
                                    actor.id(),
                                    query,
                                    input.expectedOrdinal(),
                                    mapper.valueToTree(matches).toString(),
                                    passed);
                            db.update(
                                    "update index_build set status=?,validated_at=clock_timestamp()"
                                            + " where id=?",
                                    passed ? "PASSED" : "FAILED",
                                    id);
                            return id;
                        });
        return one(
                """
                select b.id as "buildId",b.profile,b.generation,p.passed,p.matches::text as matches from index_build b join retrieval_probe p on p.build_id=b.id
                where b.id=?
                """,
                build);
    }

    private String index(
            UUID farm,
            UUID id,
            UUID profile,
            UUID revision,
            String query,
            List<Map<String, Object>> chunks) {
        var client = models.getIfAvailable();
        require(client != null && client.available(profile, farm), 409, "PROFILE_DISABLED");
        var q = client.embed(profile, farm, List.of(query)).getFirst();
        db.update("update index_build set dimensions=? where id=?", q.length, id);
        for (int start = 0; start < chunks.size(); start += 16) {
            var part = chunks.subList(start, Math.min(start + 16, chunks.size()));
            var vectors =
                    client.embed(
                            profile,
                            farm,
                            part.stream().map(r -> (String) r.get("embedding_input")).toList());
            require(vectors.size() == part.size(), 409, "BUILD_INVALID");
            for (int i = 0; i < part.size(); i++) {
                require(vectors.get(i).length == q.length, 409, "BUILD_INVALID");
                db.update(
                        "insert into chunk_embedding(build_id,revision_id,chunk_id,embedding)"
                                + " values(?,?,?,?::vector)",
                        id,
                        revision,
                        part.get(i).get("id"),
                        Arrays.toString(vectors.get(i)));
            }
        }
        return Arrays.toString(q);
    }

    public Object live(UUID farm, String query, boolean managerTest) {
        var actor = managerTest ? library.manager(farm, false) : access.farm(farm, false).user();
        return db.queryForList(
                """
                select p.title,p.source_key as "sourceKey",p.revision,p.revision_id as "revisionId",p.build_id as "buildId",
                c.id as "chunkId",c.ordinal,c.body,c.source_ranges::text as ranges
                from published_knowledge p join knowledge_chunk c on c.revision_id=p.revision_id
                where (p.farm_id is not distinct from ?::uuid or (not ? and p.farm_id is null))
                and (? or p.audience='ALL' or exists(select from qualified_reviewer v where v.farm_id=? and v.account_id=?))
                and strpos(lower(c.body),lower(?))>0 order by p.published_at desc,c.ordinal limit 20
                """,
                farm,
                managerTest,
                managerTest,
                farm,
                actor.id(),
                field(query, 240));
    }

    public UUID change(UUID farm, UUID source, String action, Change input) {
        var actor = library.manager(farm, true);
        return access.command(
                actor,
                farm,
                input,
                field(input.reason(), 240),
                () -> {
                    var s =
                            one(
                                    "select visibility_epoch from knowledge_source where id=? and"
                                            + " farm_id is not distinct from ?::uuid for update",
                                    source,
                                    farm);
                    require(
                            (long) s.get("visibility_epoch") == access.version(),
                            412,
                            "VERSION_MISMATCH");
                    var r =
                            one(
                                    "select status from document_revision where id=? and"
                                            + " source_id=? for update",
                                    input.revisionId(),
                                    source);
                    UUID old =
                            db
                                    .queryForList(
                                            "select build_id from active_publication where"
                                                    + " source_id=?",
                                            UUID.class,
                                            source)
                                    .stream()
                                    .findFirst()
                                    .orElse(null);
                    require(
                            Objects.equals(old, input.expectedActiveBuildId()),
                            409,
                            "PUBLICATION_CHANGED");
                    String event = action.toUpperCase(Locale.ROOT);
                    UUID next;
                    if (action.equals("withdraw")) {
                        require(
                                Set.of("ARCHIVED", "PUBLISHED").contains(r.get("status")),
                                409,
                                "INVALID_TRANSITION");
                        boolean remove = input.wholeSource() || r.get("status").equals("PUBLISHED");
                        next = remove ? null : old;
                        if (remove)
                            db.update("delete from active_publication where source_id=?", source);
                        if (input.wholeSource()) event = "WITHDRAW_SOURCE";
                        db.update(
                                """
                                update document_revision set status='WITHDRAWN',row_version=row_version+1
                                where source_id=? and (id=? or (? and status in ('PUBLISHED','ARCHIVED','APPROVED','IN_REVIEW','RETURNED','PENDING_REVIEW')))
                                """,
                                source,
                                input.revisionId(),
                                input.wholeSource());
                    } else {
                        boolean rebuild = action.equals("reindex");
                        require(
                                (rebuild ? "PUBLISHED" : "APPROVED").equals(r.get("status")),
                                409,
                                "INVALID_TRANSITION");
                        if (rebuild)
                            require(
                                    old != null
                                            && !old.equals(input.buildId())
                                            && !input.wholeSource(),
                                    409,
                                    "INVALID_TRANSITION");
                        var reviewed = one(REVIEW, farm, input.revisionId());
                        var b =
                                one(
                                        """
                                        select b.* from index_build b where b.source_id=? and b.revision_id=? and b.review_id=? and b.id=? and b.status='PASSED'
                                        and not exists(select from index_build newer where newer.revision_id=b.revision_id and newer.generation>b.generation)
                                        and b.expected_count=(select count(*) from knowledge_chunk where revision_id=b.revision_id)
                                        and (b.embedding_profile_id is null or b.expected_count=(select count(*) from chunk_embedding e where e.build_id=b.id))
                                        """,
                                        source,
                                        input.revisionId(),
                                        reviewed.get("review_id"),
                                        input.buildId());
                        if (b.get("embedding_profile_id") instanceof UUID profile)
                            require(
                                    models.getObject().available(profile, farm),
                                    409,
                                    "PROFILE_DISABLED");
                        next = input.buildId();
                        if (!rebuild) {
                            boolean historical =
                                    db.queryForObject(
                                            "select exists(select from publication_event where"
                                                    + " revision_id=? and action in"
                                                    + " ('PUBLISH','ROLLBACK'))",
                                            Boolean.class,
                                            input.revisionId());
                            require(
                                    historical == action.equals("rollback"),
                                    409,
                                    "INVALID_TRANSITION");
                            db.update(
                                    "update document_revision set"
                                            + " status='ARCHIVED',row_version=row_version+1 where"
                                            + " source_id=? and status='PUBLISHED'",
                                    source);
                            db.update(
                                    "update document_revision set"
                                        + " status='PUBLISHED',row_version=row_version+1 where"
                                        + " id=?",
                                    input.revisionId());
                        }
                        db.update(
                                """
                                insert into active_publication(source_id,revision_id,build_id,published_by) values(?,?,?,?)
                                on conflict(source_id) do update set revision_id=excluded.revision_id,build_id=excluded.build_id,
                                published_by=excluded.published_by,published_at=clock_timestamp()
                                """,
                                source,
                                input.revisionId(),
                                next,
                                actor.id());
                    }
                    db.update(
                            "update knowledge_source set visibility_epoch=visibility_epoch+1 where"
                                    + " id=?",
                            source);
                    return db.queryForObject(
                            """
                            insert into publication_event(source_id,revision_id,old_build_id,new_build_id,action,actor_id,reason)
                            values(?,?,?,?,?,?,?) returning id
                            """,
                            UUID.class,
                            source,
                            input.revisionId(),
                            old,
                            next,
                            event,
                            actor.id(),
                            input.reason());
                });
    }
}
