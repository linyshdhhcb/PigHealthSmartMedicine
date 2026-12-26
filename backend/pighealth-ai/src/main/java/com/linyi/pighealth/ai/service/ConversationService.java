package com.linyi.pighealth.ai.service;

import com.linyi.pighealth.ai.dto.ConversationRequests.Feedback;

import com.linyi.pighealth.ai.dto.ConversationRequests.Ask;
import com.linyi.pighealth.ai.dto.ConversationRequests.Create;
import static com.linyi.pighealth.system.exception.ApiError.*;
import java.util.*;

/** Public business service contract; persistence and transactions belong to the implementation. */
public interface ConversationService {
    public record Stream(KnowledgeSearch.Reader reader, UUID run) {}

    UUID create(UUID farm, Create input);

    Object list(UUID farm);

    Object ask(UUID farm, UUID conversation, Ask input);

    Object messages(UUID farm, UUID id, Integer beforeSequence, Integer limit);

    Map<String, Object> run(UUID farm, UUID id);

    Stream stream(UUID farm, UUID id);

    Map<String, Object> snapshot(Stream stream);

    UUID cancel(UUID farm, UUID id);

    UUID feedback(UUID farm, UUID id, Feedback input);

    Object citation(UUID farm, UUID message, String key);
}
