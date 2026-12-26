package com.linyi.pighealth.ai.worker;

import static org.assertj.core.api.Assertions.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.linyi.pighealth.ai.service.BusinessFacts.Evidence;
import com.linyi.pighealth.ai.vo.KnowledgeSearchResponses.Hit;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class AnswerEvidenceTest {
    @ParameterizedTest
    @CsvSource(delimiter='|', value={
            "CLARIFY_TIME | 2 | false | CLARIFY_TIME",
            "CLARIFY_OBJECT | 2 | false | CLARIFY_OBJECT",
            "CLARIFY_SCOPE | 1 | false | CLARIFY_SCOPE",
            "CONFLICT | 2 | true | EVIDENCE_CONFLICT",
            "INSUFFICIENT | 0 | false | INSUFFICIENT_EVIDENCE",
            "文献依据 合成材料 [D1] | 2 | true | INVALID_EVIDENCE",
            "超出本轮可见范围 [K2] | 1 | false | INVALID_EVIDENCE",
            "错误来源 [K1] [D1] | 1 | false | INVALID_EVIDENCE",
            "错误引用 [K1] [D9] | 1 | true | INVALID_EVIDENCE",
            "内容无来源 | 1 | true | INVALID_EVIDENCE",
            "业务事实 仅记录 [K1] | 1 | true | INVALID_EVIDENCE",
            "业务事实 有效两条 [D1] | 0 | true |",
            "文献依据 资料一 [K1] | 1 | false |",
    })
    void rejectsUnsupportedConclusions(String answer, int sources, boolean hasBusiness, String outcome) {
        assertThat(AnswerEvidence.refusal(answer, sources, hasBusiness)).isEqualTo(outcome);
    }

    @Test void ambiguousReferenceRequiresVisibleContext() {
        assertThat(AnswerEvidence.missingObject("这批怎么办？",List.of(),null)).isEqualTo("CLARIFY_OBJECT");
        assertThat(AnswerEvidence.missingObject("这批怎么办？",List.of("样本一"),null)).isNull();
        assertThat(AnswerEvidence.missingObject("这批怎么办？",List.of(),new Evidence(true,"{}"))).isNull();
        assertThat(AnswerEvidence.missingObject("这批记录的时间字段",List.of(),null)).isNull();
    }

    @Test void checkEveryLineOfMixedEvidence() {
        String answer = "业务事实 2 条 [D1]\n文献依据 综合结论 [K1]";
        assertThat(AnswerEvidence.refusal(answer, 1, true)).isNull();
        for (var key : List.of("[D1]", "[K1]"))
            assertThat(AnswerEvidence.refusal(answer.replace(key,""), 1, true)).isEqualTo("INVALID_EVIDENCE");
        assertThat(AnswerEvidence.refusal(answer+"\n未经核对",1,true)).isEqualTo("INVALID_EVIDENCE");
    }

    @Test void optionalHistoryIsRemovedBeforeEvidenceAndRequiredFactsAreNeverClipped() {
        var json = new ObjectMapper();
        var d1 = new Evidence(false, "frozen snapshot");
        var doc = new Hit("full primary evidence", List.of());
        var docs = List.of(doc, new Hit("secondary", List.of()));
        var history = List.of("old question".repeat(80));
        var ample = AnswerEvidence.prepare(json,"q",List.of(),docs,d1,10000);
        assertThat(ample.compacted()).isFalse();
        int limit = ample.prompt().length();
        var noHistory = AnswerEvidence.prepare(json,"q",history,docs,d1,limit);
        assertThat(noHistory.compacted()).isTrue();
        assertThat(noHistory.prompt()).isEqualTo(ample.prompt());
        var one = AnswerEvidence.prepare(json,"q",history,docs,d1,limit-1);
        assertThat(one.hits()).containsExactly(doc);
        assertThat(one.prompt()).contains("frozen snapshot","full primary evidence").doesNotContain("secondary","old question");
        assertThat(AnswerEvidence.prepare(json,"q",history,docs,d1,one.prompt().length()-1)).isNull();
    }
}
