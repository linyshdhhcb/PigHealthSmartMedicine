package com.linyi.pighealth.knowledge;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

import com.linyi.pighealth.knowledge.mapper.PublicRetrievalMapper;
import com.linyi.pighealth.knowledge.service.PublicKnowledgeRetrieval;
import com.linyi.pighealth.knowledge.vo.PublicPassage;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class PublicKnowledgeRetrievalTest {
    private final PublicRetrievalMapper mapper = mock(PublicRetrievalMapper.class);
    private final PublicKnowledgeRetrieval retrieval = new PublicKnowledgeRetrieval(mapper);

    @Test
    void questionWordsAndSingleCharactersCannotRetrieveArbitraryEvidence() {
        for (String question : List.of("  ", "请问，我需要注意什么？", "应该怎么处理呢？", "猪", "123？")) {
            assertThat(retrieval.search(question)).isEmpty();
        }
        assertThat(retrieval.find(null, UUID.randomUUID())).isEmpty();
        assertThat(retrieval.current(List.of())).isTrue();
        verifyNoInteractions(mapper);
    }

    @Test
    void ranksMeaningfulTermsOnlyAndCapsDistinctEvidence() {
        var terms = List.of("交接", "接班");
        var best = passage("交接班时要填写交接班清单");
        var candidates = List.of(passage("交接工具"), passage("交接物品"), best, passage("交接工具"), passage("接班时间"));
        when(mapper.candidates(terms)).thenReturn(candidates);
        var found = retrieval.search("请问交接班要注意什么？");
        assertThat(found).hasSize(3).startsWith(best);
        assertThat(found).extracting(PublicPassage::body).doesNotHaveDuplicates();
    }

    @Test
    void refusesAlteredTextEvenWithCorrectCitationIds() {
        var original = passage("已审核");
        var modified = new PublicPassage(original.buildId(), original.chunkId(), original.title(), 1, 0, "替换内容");
        when(mapper.current(List.of(modified))).thenReturn(List.of(original));
        assertThat(retrieval.current(List.of(modified))).isFalse();
    }

    private static PublicPassage passage(String body) {
        return new PublicPassage(UUID.randomUUID(), UUID.randomUUID(), "示例", 1, 0, body);
    }
}
