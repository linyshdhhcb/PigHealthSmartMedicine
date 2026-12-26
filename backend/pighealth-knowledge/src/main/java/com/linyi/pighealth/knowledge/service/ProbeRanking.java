package com.linyi.pighealth.knowledge.service;

import java.util.List;
import java.util.UUID;

/** Same search policy as the assistant. Input stays inside the manager's authorized corpus. */
public interface ProbeRanking {
    record Passage(UUID sourceId, UUID buildId, UUID revisionId, UUID chunkId, int revision,
                   int ordinal, String body, String embeddingInput, Double distance) {}
    record Rank(UUID buildId, UUID chunkId, Integer keyword, Integer vector, Integer fusion, Integer position) {}
    record Comparison(UUID embeddingProfileId, int expectedOrdinal, Rank candidate, Rank live) {}
    Comparison compare(String query, UUID source, UUID candidateBuild, int expectedOrdinal, UUID embedding,
                       List<Passage> corpus);
}
