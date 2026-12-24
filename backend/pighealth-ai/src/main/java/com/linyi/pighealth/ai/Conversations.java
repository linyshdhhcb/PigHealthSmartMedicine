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
    record Create(
            String title, boolean publicOnly, UUID caseId, UUID houseId, Integer windowDays) {}

    record Ask(
            String question, UUID chatProfileId, UUID embeddingProfileId, UUID rerankProfileId) {}

    record Stream(KnowledgeSearch.Reader reader, UUID run) {}

    private final JdbcTemplate db;
    private final Access access;
    private final ModelRegistry models;

    private final BusinessFacts facts;

    Conversations(JdbcTemplate db, Access access, ModelRegistry models, BusinessFacts facts) {
        this.facts = facts;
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
                () -> {
                    require(
                            (input.windowDays() == null
                                            ? input.houseId() == null
                                            : input.windowDays() >= 1
                                                    && input.windowDays() <= 90
                                                    && input.caseId() == null)
                                    && (!input.publicOnly()
                                            || input.caseId() == null
                                                    && input.windowDays() == null),
                            422,
                            "INVALID_SCOPE");
                    UUID id =
                            db.queryForObject(
                                    "insert into"
                                        + " ai_conversation(farm_id,owner_id,title,public_only,case_id,house_id,window_days)"
                                        + " values(?,?,?,?,?,?,?) returning id",
                                    UUID.class,
                                    farm,
                                    u.id(),
                                    field(input.title(), 120),
                                    input.publicOnly(),
                                    input.caseId(),
                                    input.houseId(),
                                    input.windowDays());
                    one(
                            "select id from ai_conversation v where id=? and"
                                    + " conversation_allowed(v)",
                            id);
                    return id;
                });
    }

    public Object list(UUID farm) {
        var u = access.farm(farm, false).user();
        return db.queryForList(
                """
                select id,title,case_id as "caseId",house_id as "houseId",window_days as "windowDays",public_only as "publicOnly",updated_at as "updatedAt" from ai_conversation
                where farm_id=? and owner_id=? and conversation_allowed(ai_conversation) order by updated_at desc,id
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
                                            "select public_only,case_id,window_days from"
                                                + " ai_conversation v where conversation_allowed(v)"
                                                + " and id=? and owner_id=? and farm_id=? for"
                                                + " update",
                                            conversation,
                                            u.id(),
                                            farm);
                            UUID scope = (boolean) c.get("public_only") ? null : farm;
                            boolean clinical = c.get("case_id") != null;
                            models.validateSelection(
                                    input.chatProfileId(), "CHAT", scope, clinical);
                            models.validateSelection(
                                    input.embeddingProfileId(), "EMBEDDING", scope, clinical);
                            models.validateSelection(
                                    input.rerankProfileId(), "RERANK", scope, clinical);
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
                            if (clinical || c.get("window_days") != null)
                                facts.capture(conversation, message, clinical);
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
                       select m.id,m.reply_to as "replyTo",m.role,m.sequence_no as "sequence",m.created_at as "createdAt",r.id as "runId",r.status,
                       r.error_code as "errorCode",r.warnings::text as warnings,r.chat_id as "chatProfileId",
                       (select title||' V'||revision from model_profile where id=r.chat_id) as "chatLabel",
                       (select title||' V'||revision from model_profile where id=r.embedding_id) as "embeddingLabel",
                       (select title||' V'||revision from model_profile where id=r.rerank_id) as "rerankLabel",
                       case when v.ok and d.ok then m.body end as body,not (v.ok and d.ok) as hidden,
            case when v.ok and d.ok then concat_ws(',',case when b.message_id is not null then 'D1' end,nullif(v.keys,'')) else '' end as "citationKeys"
                       from ai_conversation c join ai_message m on m.conversation_id=c.id left join answer_run r on r.message_id=m.id
                       left join business_evidence b on b.message_id=m.id
                       cross join lateral (select b.message_id is null or exists(select from readable_facts f where f.message_id=m.id) as ok) d
                       cross join lateral (select count(*)=(select count(*) from message_citation k where k.message_id=m.id) as ok,
                       coalesce(string_agg(q.key,',' order by q.key),'') as keys from visible_citations(?,?,?,?,m.id) q) v
                       where c.owner_id=? and c.farm_id=? and conversation_allowed(c)
            """;

    public Object messages(UUID farm, UUID id) {
        var u = access.farm(farm, false).user();
        one(
                "select id from ai_conversation v where id=? and owner_id=? and farm_id=? and"
                        + " conversation_allowed(v)",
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
                key.equals("D1")
                        ? facts.citation(message, farm, u.id())
                        : one(
                                """
                                select key,title,revision,revision_id as "revisionId",build_id as "buildId",chunk_id as "chunkId",ordinal,body,ranges,archived,
                                (select k.retrieval from message_citation k where k.message_id=? and k.key=v.key) as retrieval
                                from visible_citations(?,?,?,?,?) v where key=? and exists(select from ai_message m join ai_conversation c on c.id=m.conversation_id where m.id=? and conversation_allowed(c))
                                """,
                                message,
                                u.sessionId(),
                                u.id(),
                                farm,
                                u.contextVersion(),
                                message,
                                key,
                                message);
        access.audit(u, farm, "READ_CITATION", message, null);
        return result;
    }
}
