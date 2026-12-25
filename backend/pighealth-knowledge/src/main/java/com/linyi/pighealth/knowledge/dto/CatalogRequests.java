package com.linyi.pighealth.knowledge.dto;

import static com.linyi.pighealth.system.exception.ApiError.*;
import java.time.OffsetDateTime;
import java.util.*;

/** Typed API request models. */
public final class CatalogRequests {
    private CatalogRequests() {}

    public record Citation(UUID buildId, UUID chunkId) {}

    public record Input(
            String kind,
            String code,
            String category,
            String title,
            String aliases,
            String summary,
            String cautions,
            UUID reviewerId,
            OffsetDateTime expiresAt,
            List<Citation> evidence) {}

    public record Decision(String decision, String reason) {}
}
