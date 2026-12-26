package com.linyi.pighealth.knowledge.dto;

import static com.linyi.pighealth.system.exception.ApiError.*;
import java.time.OffsetDateTime;
import java.util.*;

/** Typed API request models. */
public final class DocumentReviewRequests {
    private DocumentReviewRequests() {}

    public record Assignment(UUID reviewerId, OffsetDateTime expiresAt, java.time.LocalDate renewalUntil) {}

    public record Decision(String decision, String reason, String manifestDigest, String reportDigest) {}
}
