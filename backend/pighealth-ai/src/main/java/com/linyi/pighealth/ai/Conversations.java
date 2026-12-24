package com.linyi.pighealth.ai;

import static com.linyi.pighealth.system.ApiError.*;

import com.linyi.pighealth.system.Access;
import com.linyi.pighealth.system.ApiError;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

@Service
@Transactional
public class Conversations {
    record Create(String title, boolean publicOnly) {}

    record Ask(
            String question, UUID chatProfileId, UUID embeddingProfileId, UUID rerankProfileId) {}

    record Stream(KnowledgeSearch.Reader reader, UUID run) {}

    private final JdbcTemplate db;
    private final Access access;
    private final ModelRegistry models;

    Conversations(JdbcTemplate db, Access access, ModelRegistry models) {
        this.db = db;
        this.access = access;
        this.models = models;
    }

    private Map<String, Object> one(String sql, Object... args) {
        return db.queryForList(sql, args).stream()
                .findFirst()
                .orElseThrow(() -> new ApiError(404, "NOT_FOUND"));
    }

    public UUID create(UUID farm, Create input) {
        var u = access.farm(farm, true).user();
        return access.command(
                u,
                farm,
                input,
                null,
                () ->
                        db.queryForObject(
                                """
                                insert into ai_conversation(farm_id,owner_id,title,public_only) values(?,?,?,?) returning id
                                """,
                                UUID.class,
                                farm,
                                u.id(),
                                field(input.title(), 120),
                                input.publicOnly()));
    }

    public Object list(UUID farm) {
        var u = access.farm(farm, false).user();
        return db.queryForList(
                """
                select id,title,public_only as "publicOnly",updated_at as "updatedAt" from ai_conversation
                where farm_id=? and owner_id=? order by updated_at desc,id
                """,
                farm,
                u.id());
    }

    public Object ask(UUID farm, UUID conversation, Ask input) {
        var u = access.farm(farm, true).user();
        var id =
                access.command(
                        u,
                        farm,
                        input,
                        null,
                        () -> {
                            var c =
                                    one(
                                            "select public_only from ai_conversation where id=? and"
                                                + " owner_id=? and farm_id=? for update",
                                            conversation,
                                            u.id(),
                                            farm);
                            UUID scope = (boolean) c.get("public_only") ? null : farm;
                            models.validateSelection(input.chatProfileId(), "CHAT", scope);
                            models.validateSelection(
                                    input.embeddingProfileId(), "EMBEDDING", scope);
                            models.validateSelection(input.rerankProfileId(), "RERANK", scope);
                            require(
                                    db.queryForList(
                                                    "select id from answer_run where"
                                                        + " conversation_id=? and status in"
                                                        + " ('QUEUED','RUNNING')",
                                                    conversation)
                                            .isEmpty(),
                                    409,
                                    "ANSWER_IN_PROGRESS");
                            int n =
                                    db.queryForObject(
                                            "select coalesce(max(sequence_no),0)+1 from ai_message"
                                                + " where conversation_id=?",
                                            Integer.class,
                                            conversation);
                            UUID question =
                                    db.queryForObject(
                                            "insert into"
                                                + " ai_message(conversation_id,sequence_no,role,body)"
                                                + " values(?,?,'USER',?) returning id",
                                            UUID.class,
                                            conversation,
                                            n,
                                            field(input.question(), 2048));
                            UUID message =
                                    db.queryForObject(
                                            "insert into"
                                                + " ai_message(conversation_id,sequence_no,role,reply_to)"
                                                + " values(?,?,'ASSISTANT',?) returning id",
                                            UUID.class,
                                            conversation,
                                            n + 1,
                                            question);
                            db.update(
                                    "update ai_conversation set updated_at=clock_timestamp() where"
                                        + " id=?",
                                    conversation);
                            return db.queryForObject(
                                    """
                                    insert into answer_run(conversation_id,message_id,session_id,context_epoch,trace_id,chat_id,embedding_id,rerank_id)
                                    values(?,?,?,?,?,?,?,?) returning id
                                    """,
                                    UUID.class,
                                    conversation,
                                    message,
                                    u.sessionId(),
                                    u.contextVersion(),
                                    access.trace(),
                                    input.chatProfileId(),
                                    input.embeddingProfileId(),
                                    input.rerankProfileId());
                        });
        var row =
                one(
                        "select id as \"runId\",message_id as \"messageId\" from answer_run where"
                            + " id=?",
                        id);
        row.put("events", "/api/v1/farms/" + farm + "/answer-runs/" + id + "/events");
        return row;
    }

    private static final String MESSAGES =
            """
            select m.id,m.role,m.sequence_no as "sequence",m.created_at as "createdAt",r.id as "runId",r.status,
            r.error_code as "errorCode",r.warnings::text as warnings,r.chat_id as "chatProfileId",
            case when v.ok then m.body end as body,not v.ok as hidden,case when v.ok then v.keys else '' end as "citationKeys"
            from ai_conversation c join ai_message m on m.conversation_id=c.id left join answer_run r on r.message_id=m.id
            cross join lateral (select count(*)=(select count(*) from message_citation k where k.message_id=m.id) as ok,
            coalesce(string_agg(q.key,',' order by q.key),'') as keys from visible_citations(?,?,?,?,m.id) q) v
            where c.owner_id=? and c.farm_id=?
            """;

    public Object messages(UUID farm, UUID id) {
        var u = access.farm(farm, false).user();
        one(
                "select id from ai_conversation where id=? and owner_id=? and farm_id=?",
                id,
                u.id(),
                farm);
        return db.queryForList(
                MESSAGES + " and c.id=? order by m.sequence_no",
                u.sessionId(),
                u.id(),
                farm,
                u.contextVersion(),
                u.id(),
                farm,
                id);
    }

    public Map<String, Object> run(UUID farm, UUID id) {
        return snapshot(stream(farm, id));
    }

    public Stream stream(UUID farm, UUID id) {
        var u = access.farm(farm, false).user();
        var c =
                one(
                        """
                        select c.public_only from ai_conversation c join answer_run r on r.conversation_id=c.id
                        where r.id=? and c.owner_id=? and c.farm_id=?
                        """,
                        id,
                        u.id(),
                        farm);
        return new Stream(KnowledgeSearch.Reader.of(u, (boolean) c.get("public_only")), id);
    }

    public Map<String, Object> snapshot(Stream stream) {
        var u = stream.reader();
        return one(
                MESSAGES + " and r.id=? and exists(select from knowledge_reader(?,?,?,?))",
                u.session(),
                u.account(),
                u.farm(),
                u.context(),
                u.account(),
                u.farm(),
                stream.run(),
                u.session(),
                u.account(),
                u.farm(),
                u.context());
    }

    public UUID cancel(UUID farm, UUID id) {
        var u = access.farm(farm, true).user();
        return access.command(
                u,
                farm,
                id,
                null,
                () -> {
                    one(
                            "select r.id from answer_run r join ai_conversation c on"
                                + " c.id=r.conversation_id where r.id=? and c.owner_id=? and"
                                + " c.farm_id=?",
                            id,
                            u.id(),
                            farm);
                    db.update(
                            "update answer_run set status='CANCELLED',finished_at=clock_timestamp()"
                                + " where id=? and status in ('QUEUED','RUNNING')",
                            id);
                    return id;
                });
    }

    public Object citation(UUID farm, UUID message, String key) {
        var u = access.farm(farm, false).user();
        var result =
                one(
                        """
                        select key,title,revision,revision_id as "revisionId",build_id as "buildId",chunk_id as "chunkId",ordinal,body,ranges,archived
                        from visible_citations(?,?,?,?,?) where key=?
                        """,
                        u.sessionId(),
                        u.id(),
                        farm,
                        u.contextVersion(),
                        message,
                        key);
        access.audit(u, farm, "READ_CITATION", message, null);
        return result;
    }
}
