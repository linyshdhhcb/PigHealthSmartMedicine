package com.linyi.pighealth.knowledge.service;

import com.linyi.pighealth.knowledge.mapper.PublicRetrievalMapper;
import com.linyi.pighealth.knowledge.vo.PublicPassage;
import dev.docindex.rag.Bm25;
import dev.docindex.rag.ChunkStrategy;
import dev.docindex.rag.Passage;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Portal retrieval has no caller-selectable farm, library or reviewer scope. */
@Service
@Transactional(readOnly = true)
public class PublicKnowledgeRetrieval {
    private static final int MAX_HITS = 3;
    private static final Pattern QUESTION_WORDS = Pattern.compile(
            "请问|请教|你好|告诉我|帮我|介绍一下|一下|为什么|是什么|什么|怎么样|怎么|如何|有哪些|哪些|"
                    + "能否|是否|可以|应该|需要|关于|有关|资料|知识库|具体|情况|要?注意|事项|建议|方法|"
                    + "处理|记录|问题|的|了|吗|呢|啊");
    private static final Set<String> STOP_WORDS = Set.of(
            "what", "how", "is", "the", "do", "does", "can", "are", "for", "and", "please", "about");
    private final PublicRetrievalMapper mapper;

    public PublicKnowledgeRetrieval(PublicRetrievalMapper mapper) {
        this.mapper = mapper;
    }

    public List<PublicPassage> search(String question) {
        if (question == null || question.isBlank()) return List.of();
        // Require at least one real bigram or word. BM25 also indexes individual Han characters.
        var terms = Bm25.tokens(QUESTION_WORDS.matcher(question).replaceAll(" ")).stream()
                .filter(term -> term.codePointCount(0, term.length()) > 1)
                .filter(term -> term.codePoints().anyMatch(Character::isLetter) && !STOP_WORDS.contains(term))
                .distinct().limit(32).toList();
        if (terms.isEmpty()) return List.of();
        var candidates = mapper.candidates(terms);
        if (candidates.isEmpty()) return List.of();
        var byId = candidates.stream().collect(Collectors.toMap(PublicPassage::chunkId, Function.identity()));
        var passages = candidates.stream().map(PublicKnowledgeRetrieval::passage).toList();
        var seen = new HashSet<String>();
        return KnowledgeLexical.rank(passages, String.join(" ", terms)).stream()
                .map(byId::get)
                .filter(hit -> seen.add(hit.body().strip().replaceAll("\\s+", " ")))
                .limit(MAX_HITS).toList();
    }

    private static Passage passage(PublicPassage hit) {
        String input = hit.title() + "\n" + hit.body();
        return new Passage(hit.chunkId(), hit.buildId().toString(), hit.revision(),
                new ChunkStrategy.Span(0, input.length()), input);
    }

    public Optional<PublicPassage> find(UUID buildId, UUID chunkId) {
        if (buildId == null || chunkId == null) return Optional.empty();
        return mapper.find(buildId, chunkId);
    }

    /** Check the exact text and citation in one fresh snapshot, including after a model call. */
    public boolean current(List<PublicPassage> hits) {
        if (hits.isEmpty()) return true;
        if (hits.size() > MAX_HITS) return false;
        var visible = mapper.current(hits);
        return visible.size() == hits.size() && visible.containsAll(hits);
    }
}
