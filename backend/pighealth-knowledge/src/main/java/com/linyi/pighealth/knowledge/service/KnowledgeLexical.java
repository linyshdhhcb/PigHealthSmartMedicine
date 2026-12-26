package com.linyi.pighealth.knowledge.service;

import dev.docindex.rag.Bm25;
import dev.docindex.rag.Passage;
import java.util.List;
import java.util.UUID;

/** Callers supply only the passages authorized for their own reader. */
public final class KnowledgeLexical {
    private KnowledgeLexical() {}

    public static List<UUID> rank(List<Passage> passages, String query) {
        return new Bm25(passages).retrieve(query, 20).stream()
                .filter(match -> match.similarity() > 0)
                .map(match -> match.id())
                .toList();
    }
}
