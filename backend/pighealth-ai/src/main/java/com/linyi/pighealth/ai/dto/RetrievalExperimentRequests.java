package com.linyi.pighealth.ai.dto;

import static com.linyi.pighealth.system.exception.ApiError.*;
import com.linyi.pighealth.ai.service.KnowledgeSearch.*;
import java.util.*;

/** Typed API request models. */
public final class RetrievalExperimentRequests {
    private RetrievalExperimentRequests() {}

    public record Label(String query, UUID chunkId, List<UUID> additionalChunkIds) {
        public List<UUID> expected() {
            var ids = new ArrayList<UUID>();
            ids.add(chunkId);
            if (additionalChunkIds != null) ids.addAll(additionalChunkIds);
            return ids;
        }
    }

    public record Run(UUID profileId, UUID rerankProfileId, List<Label> labels, boolean synthetic) {}

    public record Sample(int question, String method, int rank, UUID chunkId, Boolean supported) {}

    public record Repeat(boolean synthetic, UUID compareRerankProfileId) {}
}
