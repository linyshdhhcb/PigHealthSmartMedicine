package com.linyi.pighealth.ai.service;

import com.linyi.pighealth.ai.vo.KnowledgeSearchResponses.Hit;
import com.linyi.pighealth.ai.vo.KnowledgeSearchResponses.Source;
import com.linyi.pighealth.knowledge.service.ProbeRanking;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;

@Service
public class ProbeRankingService implements ProbeRanking {
    @Override
    public Comparison compare(String query, UUID source, UUID build, int ordinal, UUID profile, List<Passage> corpus) {
        List<Passage> candidate = corpus.stream()
                .filter(p -> !source.equals(p.sourceId()) || build.equals(p.buildId())).toList();
        List<Passage> live = corpus.stream().filter(p -> !build.equals(p.buildId())).toList();
        return new Comparison(profile, ordinal, rank(query, source, ordinal, candidate),
                rank(query, source, ordinal, live));
    }

    private Rank rank(String query, UUID sourceId, int ordinal, List<Passage> rows) {
        var target = rows.stream().filter(r -> sourceId.equals(r.sourceId()) && r.ordinal() == ordinal)
                .findFirst().orElse(null);
        if (target == null) return null;
        var chunks = rows.stream().map(p -> new KnowledgeSearch.Chunk(
                new Source(p.sourceId(), p.buildId(), p.revisionId(), p.chunkId(),
                        "", p.revision(), p.ordinal(), "[]", null),
                p.body(), p.embeddingInput(), null)).toList();
        var lexical = KnowledgeSearch.lexical(chunks, query);
        var vector = rows.stream().filter(r -> r.distance() != null)
                .sorted(Comparator.comparing(Passage::distance).thenComparing(r -> r.chunkId().toString()))
                .limit(20).map(Passage::chunkId).toList();
        var pool = KnowledgeSearch.pool(chunks, lexical, vector);
        UUID id = target.chunkId();
        return new Rank(target.buildId(), id, position(lexical, id), position(vector, id),
                primaryRank(pool, id), primaryRank(KnowledgeSearch.diversify(pool), id));
    }

    // The answer writer cites the first source of each deduplicated passage.
    private Integer primaryRank(List<Hit> hits, UUID target) {
        return position(hits.stream().map(h -> h.sources().getFirst().chunkId()).toList(), target);
    }

    private Integer position(List<UUID> ids, UUID target) {
        int index = ids.indexOf(target);
        return index < 0 ? null : index + 1;
    }
}
