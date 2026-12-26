package com.linyi.pighealth.ai.dto;

import static com.linyi.pighealth.system.exception.ApiError.*;
import java.util.*;

/** Typed API request models. */
public final class ConversationRequests {
    private ConversationRequests() {}

    public record Feedback(String category, String previous) {}

    public record Create(
            String title, boolean publicOnly, UUID caseId, UUID houseId, Integer windowDays) {}

    public record Ask(
            String question, UUID chatProfileId, UUID embeddingProfileId, UUID rerankProfileId) {}
}
