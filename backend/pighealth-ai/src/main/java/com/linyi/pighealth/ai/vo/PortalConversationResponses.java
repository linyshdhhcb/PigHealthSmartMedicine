package com.linyi.pighealth.ai.vo;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class PortalConversationResponses {
    private PortalConversationResponses() {}

    public record Summary(UUID id, String title, long version, Instant updatedAt, int turnCount) {}
    public record Turn(UUID id, int sequence, String question, PortalAnswer answer, Instant createdAt) {}
    public record Detail(Summary conversation, List<Turn> turns) {}
    public record Completed(Summary conversation, Turn turn) {}
    public record Text(String text) {}
    public record Failure(String code) {}
}
