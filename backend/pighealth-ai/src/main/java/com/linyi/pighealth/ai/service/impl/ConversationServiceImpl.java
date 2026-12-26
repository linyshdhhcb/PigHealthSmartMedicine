package com.linyi.pighealth.ai.service.impl;

import com.linyi.pighealth.ai.service.ConversationService;
import com.linyi.pighealth.ai.service.ConversationService.Stream;
import com.linyi.pighealth.ai.service.BusinessFacts;
import com.linyi.pighealth.ai.service.KnowledgeSearch;
import com.linyi.pighealth.ai.service.ModelRegistry;

import com.linyi.pighealth.ai.dto.ConversationRequests.Ask;
import com.linyi.pighealth.ai.dto.ConversationRequests.Create;
import com.linyi.pighealth.ai.dto.ConversationRequests.Feedback;

import static com.linyi.pighealth.system.exception.ApiError.*;

import com.linyi.pighealth.system.security.Access;
import com.linyi.pighealth.system.exception.ApiError;

import com.linyi.pighealth.ai.mapper.ConversationsMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

@Service
@Transactional
public class ConversationServiceImpl implements ConversationService {




    private final ConversationsMapper mapper;
    private final Access access;
    private final ModelRegistry models;

    private final BusinessFacts facts;

    public ConversationServiceImpl(ConversationsMapper mapper, Access access, ModelRegistry models, BusinessFacts facts) {
        this.facts = facts;
        this.mapper = mapper;
        this.access = access;
        this.models = models;
    }

    private <T> T oneRows(List<T> rows) {
        return rows.stream().findFirst().orElseThrow(() -> new ApiError(404, "NOT_FOUND"));
    }

    @Override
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

    @Override
    public Object list(UUID farm) {
        var u = access.farm(farm, false).user();
        return mapper.findConversations(farm, u.id());
    }

    @Override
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
                            UUID scope = c.getPublicOnly() ? null : farm;
                            boolean clinical = c.getCaseId() != null;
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
                            if (clinical || c.getWindowDays() != null)
                                facts.capture(conversation, message, clinical);
                            mapper.touchConversation(conversation);
                            return mapper.insertRun(conversation, message, u.sessionId(), u.contextVersion(), access.trace(), input.chatProfileId(), input.embeddingProfileId(), input.rerankProfileId());
                        });
        var row =
                oneRows(mapper.findRunReceipt(id));
        row.put("events", "/api/v1/farms/" + farm + "/answer-runs/" + id + "/events");
        return row;
    }

    @Override
    public Object messages(UUID farm, UUID id, Integer beforeSequence, Integer limit) {
        var u = access.farm(farm, false).user();
        oneRows(mapper.findOwnedConversation(id, u.id(), farm));
        require((limit == null || limit > 0 && limit <= 100)
                && (beforeSequence == null || beforeSequence > 0 && limit != null), 422, "INVALID_REQUEST");
        return mapper.findMessages(u.sessionId(), u.id(), farm, u.contextVersion(), id, beforeSequence, limit);
    }

    @Override
    public Map<String, Object> run(UUID farm, UUID id) {
        return snapshot(stream(farm, id));
    }

    @Override
    public Stream stream(UUID farm, UUID id) {
        var u = access.farm(farm, false).user();
        var c =
                oneRows(mapper.findStream(id, u.id(), farm));
        return new Stream(KnowledgeSearch.Reader.of(u, (boolean) c.get("public_only")), id);
    }

    @Override
    public Map<String, Object> snapshot(Stream stream) {
        var u = stream.reader();
        return oneRows(mapper.findSnapshot(u.session(), u.account(), u.farm(), u.context(), stream.run()));
    }

    @Override
    public UUID feedback(UUID farm, UUID id, Feedback input) {
        var u = access.farm(farm, true).user();
        var categories = Set.of("HELPFUL", "INCORRECT", "CITATION", "INCOMPLETE");
        require(input.category() != null
                        && (categories.contains(input.category()) || "CLEAR".equals(input.category()))
                        && (input.previous() == null || categories.contains(input.previous())),
                422, "INVALID_REQUEST");
        return access.command(u, farm, input, null, () -> {
            var row = oneRows(mapper.findSnapshot(u.sessionId(), u.id(), farm, u.contextVersion(), id));
            require("COMPLETED".equals(row.get("status")) && row.get("body") != null, 404, "NOT_FOUND");
            String category = "CLEAR".equals(input.category()) ? null : input.category();
            require(mapper.updateFeedback(id, u.id(), farm, category, input.previous()) == 1,
                    412, "CHANGED");
            access.audit(u, farm, "ANSWER_FEEDBACK", id, null);
            return id;
        });
    }

    @Override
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

    @Override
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
