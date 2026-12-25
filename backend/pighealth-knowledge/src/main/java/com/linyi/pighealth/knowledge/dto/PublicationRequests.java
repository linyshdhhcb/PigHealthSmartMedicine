package com.linyi.pighealth.knowledge.dto;

import static com.linyi.pighealth.system.exception.ApiError.*;
import java.util.*;

/** Typed API request models. */
public final class PublicationRequests {
    private PublicationRequests() {}

    public record Probe(UUID revisionId, String query, Integer expectedOrdinal, UUID embeddingProfileId) {}

    public record Change(
            UUID revisionId,
            UUID buildId,
            UUID expectedActiveBuildId,
            String reason,
            boolean wholeSource) {}
}
