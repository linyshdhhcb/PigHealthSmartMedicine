package com.linyi.pighealth.ai.vo;

import static com.linyi.pighealth.system.exception.ApiError.*;
import java.util.*;

/** Typed response models; never expose persistence entities directly. */
public final class KnowledgeSearchResponses {
    private KnowledgeSearchResponses() {}

    public record Source(
            UUID sourceId,
            UUID buildId,
            UUID revisionId,
            UUID chunkId,
            String title,
            int revision,
            int ordinal,
            String ranges,
            String retrieval) {
        public Source matched(List<UUID> lexical, List<UUID> vector) {
            String channel =
                    vector.contains(chunkId)
                            ? (lexical.contains(chunkId) ? "BOTH" : "VECTOR")
                            : "BM25";
            return new Source(
                    sourceId,
                    buildId,
                    revisionId,
                    chunkId,
                    title,
                    revision,
                    ordinal,
                    ranges,
                    channel);
        }
    }

    public record Hit(String body, List<Source> sources) {}

    public record Result(List<Hit> hits, List<String> warnings) {}
}
