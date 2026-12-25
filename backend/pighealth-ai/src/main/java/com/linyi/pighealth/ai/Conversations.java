package com.linyi.pighealth.ai;

import static com.linyi.pighealth.system.ApiError.*;

import com.linyi.pighealth.system.Access;
import com.linyi.pighealth.system.ApiError;

import com.linyi.pighealth.ai.mapper.ConversationsMapper;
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

    private final ConversationsMapper mapper;
    private final Access access;
    private final ModelRegistry models;

    private final BusinessFacts facts;

    Conversations(ConversationsMapper mapper, Access access, ModelRegistry models, BusinessFacts facts) {
        this.facts = facts;
        this.mapper = mapper;
        this.access = access;
        this.models = models;
    }

    private Map<String,Object> oneRows(List<Map<String,Object>> rows) {
        return rows.stream().findFirst().orElseThrow(() -> new ApiError(404, "NOT_FOUND"));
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
                            mapper.insertConversation(farm, u.id(), field(input.title(),120), input.publicOnly(), input.caseId(), input.houseId(), input.windowDays());
                    oneRows(mapper.findAllowedConversation(id));
                    return id;
                });
    }

    public Object list(UUID farm) {
        var u = access.farm(farm, false).user();
        return mapper.findConversations(farm, u.id());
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
                                    oneRows(mapper.lockConversation(conversation, u.id(), farm));
                            UUID scope = (boolean) c.get("public_only") ? null : farm;
                            boolean clinical = c.get("case_id") != null;
                            models.validateSelection(
                                    input.chatProfileId(), "CHAT", scope, clinical);
                            models.validateSelection(
                                    input.embeddingProfileId(), "EMBEDDING", scope, clinical);
                            models.validateSelection(
                                    input.rerankProfileId(), "RERANK", scope, clinical);
                            require(
                                    mapper.findActiveRuns(conversation)
                                            .isEmpty(),
                                    409,
                                    "ANSWER_IN_PROGRESS");
                            int n =
                                    mapper.nextSequence(conversation);
                            UUID question =
                                    mapper.insertQuestion(conversation, n, field(input.question(), 2048));
                            UUID message =
                                    mapper.insertAnswer(conversation, n + 1, question);
                            if (clinical || c.get("window_days") != null)
                                facts.capture(conversation, message, clinical);
                            mapper.touchConversation(conversation);
                            return mapper.insertRun(conversation, message, u.sessionId(), u.contextVersion(), access.trace(), input.chatProfileId(), input.embeddingProfileId(), input.rerankProfileId());
                        });
        var row =
                oneRows(mapper.findRunReceipt(id));
        row.put("events", "/api/v1/farms/" + farm + "/answer-runs/" + id + "/events");
        return row;
    }

    public Object messages(UUID farm, UUID id) {
        var u = access.farm(farm, false).user();
        oneRows(mapper.findOwnedConversation(id, u.id(), farm));
        return mapper.findMessages(u.sessionId(), u.id(), farm, u.contextVersion(), id);
    }

    public Map<String, Object> run(UUID farm, UUID id) {
        return snapshot(stream(farm, id));
    }

    public Stream stream(UUID farm, UUID id) {
        var u = access.farm(farm, false).user();
        var c =
                oneRows(mapper.findStream(id, u.id(), farm));
        return new Stream(KnowledgeSearch.Reader.of(u, (boolean) c.get("public_only")), id);
    }

    public Map<String, Object> snapshot(Stream stream) {
        var u = stream.reader();
        return oneRows(mapper.findSnapshot(u.session(), u.account(), u.farm(), u.context(), stream.run()));
    }

    public UUID cancel(UUID farm, UUID id) {
        var u = access.farm(farm, true).user();
        return access.command(
                u,
                farm,
                id,
                null,
                () -> {
                    oneRows(mapper.findOwnedRun(id, u.id(), farm));
                    mapper.cancelRun(id);
                    return id;
                });
    }

    public Object citation(UUID farm, UUID message, String key) {
        var u = access.farm(farm, false).user();
        var result =
                key.equals("D1")
                        ? facts.citation(message, farm, u.id())
                        : oneRows(mapper.findCitation(message, u.sessionId(), u.id(), farm, u.contextVersion(), key));
        access.audit(u, farm, "READ_CITATION", message, null);
        return result;
    }
}
