package com.linyi.pighealth.knowledge;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.setup.MockMvcBuilders.standaloneSetup;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.linyi.pighealth.knowledge.controller.PublicCatalogController;
import com.linyi.pighealth.knowledge.mapper.CatalogMapper;
import com.linyi.pighealth.knowledge.service.Catalog;
import com.linyi.pighealth.knowledge.service.PublicCatalog;
import com.linyi.pighealth.knowledge.vo.PublicCatalogEntry;
import com.linyi.pighealth.system.exception.ApiError;
import com.linyi.pighealth.system.security.Access;
import java.io.IOException;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.web.servlet.MockMvc;

class PublicCatalogTest {
    private static final String PATH = "/api/v1/public/catalog";
    private final ObjectMapper json = new ObjectMapper();
    private final PublicCatalog catalog;
    private final MockMvc mvc;

    PublicCatalogTest() throws IOException {
        catalog = new PublicCatalog(json);
        mvc = standaloneSetup(new PublicCatalogController(catalog)).build();
    }

    @ParameterizedTest
    @ValueSource(strings = {"DISEASE", "MEDICINE"})
    void anonymousAndIdentifiedReadersGetOnlyTheSamePublicCards(String kind) throws Exception {
        var guest = mvc.perform(get(PATH).param("kind", kind))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
        var member = mvc.perform(get(PATH).param("kind", kind).principal(() -> "fixture")
                        .param("farmId", UUID.randomUUID().toString()).param("status", "DRAFT"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
        assertThat(member).isEqualTo(guest);
        var rows = json.readTree(guest);
        assertThat(rows.size()).isGreaterThanOrEqualTo("DISEASE".equals(kind) ? 36 : 37);
        for (var row : rows) {
            assertThat(row.fieldNames()).toIterable().containsExactlyInAnyOrder(
                    "kind", "slug", "title", "category", "aliases", "summary", "cautions", "source", "sourceUrl");
            assertThat(row.path("kind").asText()).isEqualTo(kind);
            assertThat(row.path("sourceUrl").asText()).startsWith("https://");
        }
        assertThat(json.readValue(guest, PublicCatalogEntry[].class))
                .containsExactlyElementsOf(catalog.entries().stream().filter(c -> kind.equals(c.kind())).toList());
    }

    @Test
    void noWriteOrPrivateProjectionCanBeRequested() throws Exception {
        mvc.perform(post(PATH).param("kind", "MEDICINE")).andExpect(status().isMethodNotAllowed());
        mvc.perform(get(PATH)).andExpect(status().isBadRequest());
        for (String kind : new String[]{"", "ALL", "DISEASE,MEDICINE", "DRAFT", "CATALOG_REVIEW"}) {
            assertThatThrownBy(() -> catalog.list(kind)).isInstanceOf(ApiError.class).hasMessage("INVALID_CODE");
        }
        assertThatThrownBy(() -> catalog.entries().clear()).isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> catalog.entries().getFirst().aliases().clear())
                .isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    void publicAccessDoesNotAuthorizeFarmOrPlatformCatalogReads() {
        var access = mock(Access.class);
        var mapper = mock(CatalogMapper.class);
        var internal = new Catalog(mapper, access);
        var farm = UUID.randomUUID();
        when(access.farm(farm, false)).thenThrow(new ApiError(404, "NOT_FOUND"));
        when(access.platform()).thenThrow(new ApiError(403, "ACTION_FORBIDDEN"));
        assertThat(catalog.list("DISEASE")).isNotEmpty();
        assertThatThrownBy(() -> internal.list(farm, "DISEASE", UUID.randomUUID())).hasMessage("NOT_FOUND");
        assertThatThrownBy(() -> internal.list(null, null, null)).hasMessage("ACTION_FORBIDDEN");
        verifyNoInteractions(mapper);
    }
}
