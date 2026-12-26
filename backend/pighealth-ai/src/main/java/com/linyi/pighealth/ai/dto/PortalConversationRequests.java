package com.linyi.pighealth.ai.dto;

import java.util.UUID;

public final class PortalConversationRequests {
    private PortalConversationRequests() {}

    public record Send(UUID conversationId, Long version, UUID requestId, String question) {
        @Override public String toString() { return "Send[redacted]"; }
    }

    public record Rename(String title, Long version) {
        @Override public String toString() { return "Rename[redacted]"; }
    }
}
