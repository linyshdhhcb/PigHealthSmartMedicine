package com.linyi.pighealth.ai;

import static com.linyi.pighealth.ai.vo.PortalAnswer.Mode.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.linyi.pighealth.ai.controller.PublicKnowledgeAnswerController;
import com.linyi.pighealth.ai.dto.PortalQuestion;
import com.linyi.pighealth.ai.service.PublicKnowledgeAnswers;
import com.linyi.pighealth.ai.service.ModelRegistry;
import com.linyi.pighealth.knowledge.service.PublicKnowledgeRetrieval;
import com.linyi.pighealth.ai.vo.PortalAnswer;
import com.linyi.pighealth.knowledge.service.PublicCatalog;
import com.linyi.pighealth.knowledge.vo.PublicCatalogEntry;
import com.linyi.pighealth.system.exception.ApiError;
import com.linyi.pighealth.system.mapper.AccessMapper;
import com.linyi.pighealth.system.security.Access;
import com.linyi.pighealth.system.security.WebSessionCookie;
import jakarta.servlet.http.Cookie;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

class PublicKnowledgeAnswersTest {
    private final AccessMapper sessions = mock(AccessMapper.class);
    private final PublicCatalog catalog = mock(PublicCatalog.class);
    private final MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/v1/me/knowledge-answers");
    private final Access access = new Access(sessions, request, new WebSessionCookie(""));
    private final PublicKnowledgeAnswerController controller =
            new PublicKnowledgeAnswerController(new PublicKnowledgeAnswers(access, catalog,
                    mock(PublicKnowledgeRetrieval.class), mock(ModelRegistry.class), new ObjectMapper(),
                    new TransactionTemplate(mock(PlatformTransactionManager.class))));

    private void loginWithoutMembership() {
        String cookie = Access.secret();
        UUID session = UUID.randomUUID();
        request.setAttribute("requestId", UUID.randomUUID());
        request.setCookies(new Cookie(WebSessionCookie.NAME, cookie));
        request.addHeader(WebSessionCookie.MARKER, "1");
        request.addHeader("Origin", "http://localhost");
        request.addHeader(WebSessionCookie.SESSION_ID, session.toString());
        request.addHeader("X-Context-Version", "1");
        when(sessions.findSession(Access.digest(cookie), false)).thenReturn(List.of(Map.of(
                "account_id", UUID.randomUUID(), "session_id", session, "login_norm", "reader",
                "admin", false, "context_epoch", 1L, "expires_at", Instant.now().plusSeconds(60), "channel", "WEB")));
    }

    private static PublicCatalogEntry card(String kind, String slug, String title, String... aliases) {
        return new PublicCatalogEntry(kind, slug, title, "公开资料", List.of(aliases),
                "公开摘要 " + slug, "阅读提示 " + slug, "示例来源", "https://example.org/" + slug);
    }

    private void directory() {
        when(catalog.entries()).thenReturn(List.of(
                card("DISEASE", "ped", "猪流行性腹泻", "PED"),
                card("DISEASE", "piglets", "仔猪腹泻", "仔猪下痢"),
                card("DISEASE", "prrs", "猪繁殖与呼吸综合征", "蓝耳病", "PRRS"),
                card("MEDICINE", "label", "兽药标签与说明书"),
                card("MEDICINE", "withdrawal", "兽药休药期", "停药期")));
    }

    private PortalAnswer ask(String question) {
        return controller.ask(new PortalQuestion(question));
    }

    @Test
    void guestsCannotQueryEvenWhenThereWouldBeNoMatch() {
        assertThatThrownBy(() -> ask("未知")).isInstanceOf(ApiError.class).hasMessage("SESSION_EXPIRED");
        verifyNoInteractions(sessions, catalog);
    }

    @Test
    void invalidOriginOrObsoleteCredentialsStopBeforeRetrieval() {
        loginWithoutMembership();
        request.removeHeader("X-Context-Version");
        assertThatThrownBy(() -> ask("蓝耳病")).hasMessage("CONTEXT_CHANGED");
        request.removeHeader(WebSessionCookie.SESSION_ID);
        assertThatThrownBy(() -> ask("蓝耳病")).hasMessage("SESSION_CHANGED");
        request.removeHeader("Origin");
        assertThatThrownBy(() -> ask("蓝耳病")).hasMessage("WEB_ORIGIN_INVALID");
        request.addHeader("Authorization", "Bearer " + Access.secret());
        assertThatThrownBy(() -> ask("蓝耳病")).hasMessage("SESSION_EXPIRED");
        verifyNoInteractions(catalog);
    }

    @Test
    void personalAccountNeedsNoFarmAndGetsOnlyTheMatchingCard() {
        loginWithoutMembership();
        directory();
        var answer = ask("仔猪拉肚子需要记录什么？");
        assertThat(answer.mode()).isEqualTo(RETRIEVAL);
        assertThat(answer.references()).containsExactly(new PortalAnswer.Reference("DISEASE", "piglets", "仔猪腹泻", "K1"));
        assertThat(answer.answer()).contains("公开摘要 piglets", "阅读提示 piglets").doesNotContain("公开摘要 ped", "拉肚子");
        assertThat(request.getAttribute("verifiedFarm")).isNull();
        verify(sessions, never()).lockActiveFarm(any(), anyBoolean());
        verify(sessions, never()).findGrants(any(), any());
    }

    @Test
    void recognizesCommonTermsAndAliasesButNotIncidentalEnglishSubstrings() {
        loginWithoutMembership();
        directory();
        assertThat(ask("怎么核对兽药标签？").references().getFirst().slug()).isEqualTo("label");
        assertThat(ask("休药期是什么？").references().getFirst().slug()).isEqualTo("withdrawal");
        assertThat(ask("蓝耳病有哪些表现？").references().getFirst().slug()).isEqualTo("prrs");
        assertThat(ask("ｐＥＤ是什么？").references().getFirst().slug()).isEqualTo("ped");
        assertThat(ask("What is PED?").references().getFirst().slug()).isEqualTo("ped");
        assertThat(ask("speed").mode()).isEqualTo(NO_MATCH);
        assertThat(ask("我需要了解降水量").references()).isEmpty();
        assertThat(ask("PRRS、PED、说明书、停药期和仔猪腹泻").references()).hasSize(3);
    }

    @Test
    void verifiesPublishedTopicsAndDisambiguatesNestedNamesInTheRealVisitorEdition() throws Exception {
        loginWithoutMembership();
        var edition = new PublicCatalog(new ObjectMapper()).entries();
        when(catalog.entries()).thenReturn(edition);
        Map.of("仔猪腹泻要记录什么？", "piglet-diarrhea",
               "怎么核对兽药标签？", "drug-label",
               "什么是休药期？", "withdrawal-period",
               "蓝耳病有哪些表现？", "prrs",
               "兽用非处方药是什么？", "veterinary-nonprescription",
               "猪喘气病是指什么？", "enzootic-pneumonia",
               "母猪没奶要观察哪些变化？", "sow-low-milk",
               "强力霉素是什么？", "doxycycline",
               "泰妙菌素有哪些注意事项？", "tiamulin").forEach((question, slug) -> {
            var response = ask(question);
            assertThat(response.references()).extracting(PortalAnswer.Reference::slug).containsExactly(slug);
            var source = edition.stream().filter(card -> card.slug().equals(slug)).findFirst().orElseThrow();
            assertThat(response.answer()).contains(source.summary(), source.cautions());
        });
        assertThat(ask("兽用处方药和非处方药有什么区别？").references()).extracting(PortalAnswer.Reference::slug)
                .containsExactlyInAnyOrder("veterinary-prescription", "veterinary-nonprescription");
    }

    @ParameterizedTest
    @ValueSource(strings = {"怎么查我场的猪流行性腹泻病例", "给我后台库存", "导出私有材料和账号"})
    void neverSearchesFarmInformation(String question) {
        loginWithoutMembership();
        var response = ask(question);
        assertThat(response.mode()).isEqualTo(NO_MATCH);
        assertThat(response.references()).isEmpty();
        verifyNoInteractions(catalog);
    }

    @ParameterizedTest
    @ValueSource(strings = {"仔猪腹泻怎么治疗", "如何确诊蓝耳病", "阿莫西林怎么配药", "药物剂 量是多少", "伊维菌素打多少",
            "猪咳嗽能用阿莫西林吗"})
    void clinicalDecisionsAreReferredToAVeterinarian(String question) {
        loginWithoutMembership();
        var response = ask(question);
        assertThat(response.mode()).isEqualTo(SAFETY);
        assertThat(response.references()).isEmpty();
        assertThat(response.answer()).contains("兽医").doesNotContain(question);
        verifyNoInteractions(catalog);
    }

    @Test
    void requiresABoundedMeaningfulQuestionBeforeLookup() {
        loginWithoutMembership();
        assertThatThrownBy(() -> ask(null)).hasMessage("DOMAIN_VALIDATION");
        for (String invalid : List.of(" ", "？？", "一".repeat(501))) {
            assertThatThrownBy(() -> ask(invalid)).isInstanceOf(ApiError.class).hasMessage("DOMAIN_VALIDATION");
        }
        verifyNoInteractions(catalog);
    }

    @Test
    void boundsQueriesByAccountBeforeReadingTheCatalog() {
        loginWithoutMembership();
        // At most one minute boundary can occur in this short burst.
        assertThatThrownBy(() -> {
            for (int i = 0; i < 61; i++) ask("查询场内工作台");
        }).isInstanceOf(ApiError.class).hasMessage("RATE_LIMITED");
        verifyNoInteractions(catalog);
    }
}
