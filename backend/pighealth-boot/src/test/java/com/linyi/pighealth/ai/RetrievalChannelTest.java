package com.linyi.pighealth.ai;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

class RetrievalChannelTest {
    private KnowledgeSearch.Chunk chunk(String text) {
        UUID id = UUID.randomUUID();
        var source = new KnowledgeSearch.Source(id, id, id, id, "sample", 1, 0, "[]", null);
        return new KnowledgeSearch.Chunk(source, text, text, null);
    }

    @Test
    void identicalBodiesKeepSeparateRetrievalEvidence() {
        var keyword = chunk("same text");
        var vector = chunk("same  text");
        var hybrid = chunk("other");
        var hits =
                KnowledgeSearch.compare(
                        List.of(keyword, vector, hybrid),
                        List.of(keyword.source().chunkId(), hybrid.source().chunkId()),
                        List.of(vector.source().chunkId(), hybrid.source().chunkId()));
        assertThat(hits).hasSize(2);
        assertThat(hits.getFirst().sources().getFirst().retrieval()).isEqualTo("BOTH");
        var merged = hits.getLast().sources();
        assertThat(merged).hasSize(2);
        assertThat(merged)
                .anyMatch(
                        s ->
                                s.chunkId().equals(keyword.source().chunkId())
                                        && "BM25".equals(s.retrieval()));
        assertThat(merged)
                .anyMatch(
                        s ->
                                s.chunkId().equals(vector.source().chunkId())
                                        && "VECTOR".equals(s.retrieval()));
        assertThat(keyword.source().retrieval()).isNull();
    }
}
