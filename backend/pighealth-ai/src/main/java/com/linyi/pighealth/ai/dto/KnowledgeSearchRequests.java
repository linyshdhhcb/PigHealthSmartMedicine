package com.linyi.pighealth.ai.dto;

import static com.linyi.pighealth.system.exception.ApiError.*;
import java.util.*;

/** Typed API request models. */
public final class KnowledgeSearchRequests {
    private KnowledgeSearchRequests() {}

    public record Query(
            String query, boolean publicOnly, UUID embeddingProfileId, UUID rerankProfileId) {}
}
