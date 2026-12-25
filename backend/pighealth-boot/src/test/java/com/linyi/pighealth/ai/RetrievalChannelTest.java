package com.linyi.pighealth.ai;

import com.linyi.pighealth.ai.vo.KnowledgeSearchResponses;

import com.linyi.pighealth.ai.service.KnowledgeSearch;
import com.linyi.pighealth.ai.service.RetrievalExperimentService;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

class RetrievalChannelTest {
    private KnowledgeSearch.Chunk chunk(String text) {
        UUID id = UUID.randomUUID();
        var source = new KnowledgeSearchResponses.Source(id, id, id, id, "sample", 1, 0, "[]", null);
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

    @Test
    void recallCountsDistinctEvidenceAndRankUsesFirstMatch() {
        var first = chunk("a").source();
        var second = chunk("b").source();
        var other = chunk("c").source();
        var absent = chunk("unseen").source();
        var miss = new KnowledgeSearchResponses.Hit("other", List.of(other));
        var hits =
                List.of(
                        miss,
                        new KnowledgeSearchResponses.Hit("merged", List.of(first, second)),
                        new KnowledgeSearchResponses.Hit("duplicate", List.of(first)),
                        miss,
                        miss,
                        new KnowledgeSearchResponses.Hit("late", List.of(absent)));
        assertThat(
                        RetrievalExperimentService.metric(
                                hits,
                                List.of(first.chunkId(), second.chunkId(), absent.chunkId()),
                                System.nanoTime()))
                .containsEntry("rank", 2)
                .containsEntry("matched", 2)
                .containsEntry("recallAt5", 2d / 3)
                .containsEntry("reciprocalRank", 0.5d);
        assertThat(RetrievalExperimentService.metric(hits, List.of(absent.chunkId()), System.nanoTime()))
                .containsEntry("rank", 0)
                .containsEntry("recallAt5", 0d)
                .containsEntry("reciprocalRank", 0d);
    }
}
