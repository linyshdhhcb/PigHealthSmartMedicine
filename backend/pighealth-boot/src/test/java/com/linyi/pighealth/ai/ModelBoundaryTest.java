package com.linyi.pighealth.ai;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.linyi.pighealth.ai.integration.ModelEndpoints;
import com.linyi.pighealth.ai.integration.ModelTransport;
import com.linyi.pighealth.ai.mapper.ModelRegistryMapper;
import com.linyi.pighealth.ai.service.ModelRegistry;
import com.linyi.pighealth.ai.vo.ModelResponses.Ranked;
import com.linyi.pighealth.system.exception.ApiError;
import com.linyi.pighealth.system.security.Access;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.env.MockEnvironment;

class ModelBoundaryTest {
    private final ObjectMapper json = new ObjectMapper();
    private final ModelRegistryMapper profiles = mock(ModelRegistryMapper.class);
    private final ModelTransport transport = mock(ModelTransport.class);
    private final ModelEndpoints routes = new ModelEndpoints(
            new MockEnvironment().withProperty("PIGHEALTH_MODEL_ENDPOINTS", """
                    {"LOCAL":{"CHAT":"http://localhost/chat","EMBEDDING":"http://localhost/embed",
                              "RERANK":"http://localhost/rank","keyRequired":false}}
                    """), json);
    private final ModelRegistry models = new ModelRegistry(mock(Access.class), profiles, routes, transport);
    private final UUID farm = UUID.randomUUID(), profile = UUID.randomUUID();

    private void configure(String purpose) {
        var route = routes.resolve("LOCAL", purpose);
        var row = new HashMap<String, Object>(Map.of(
                "id", profile, "farmId", farm, "enabled", true, "permittedScope", "FARM",
                "purpose", purpose, "endpointRef", "LOCAL", "endpointUrl", route.uri().toString(),
                "modelName", "sample", "maxInputChars", 128, "timeoutSeconds", 3));
        if (purpose.equals("EMBEDDING")) row.put("dimensions", 2);
        when(profiles.findProfile(profile, false)).thenReturn(List.of(row));
    }

    @ParameterizedTest
    @ValueSource(strings = {"CHAT", "EMBEDDING", "RERANK"})
    void ordinaryFarmModelsNeverReceiveOtherScopes(String purpose) {
        configure(purpose);
        assertThatThrownBy(() -> invoke(purpose, UUID.randomUUID(), false)).hasMessage("MODEL_SCOPE");
        assertThatThrownBy(() -> invoke(purpose, null, false)).hasMessage("MODEL_SCOPE");
        assertThatThrownBy(() -> invoke(purpose, farm, true)).hasMessage("MODEL_SCOPE");
        verifyNoInteractions(transport);
        verify(profiles, never()).insertModelCall(any(), any(), any(), any(), anyLong(), anyInt(),
                any(), any(), any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"CHAT", "EMBEDDING", "RERANK"})
    void explicitProviderErrorAlwaysDiscardsPartialData(String purpose) {
        configure(purpose);
        var result = json.createObjectNode();
        switch (purpose) {
            case "CHAT" -> result.putArray("choices").addObject().putObject("message").put("content", "sample");
            case "EMBEDDING" -> result.putArray("data").addObject().put("index", 0).putArray("embedding").add(1).add(0);
            case "RERANK" -> result.putArray("results").addObject().put("index", 0).put("relevance_score", 1);
        }
        var failed = result.deepCopy();
        failed.putObject("error").put("message", "private provider detail");
        when(transport.send(eq(routes.resolve("LOCAL", purpose)), eq(3), any())).thenReturn(
                failed, result, result.deepCopy().putNull("error"));

        assertThatThrownBy(() -> invoke(purpose, farm, false)).isInstanceOf(ApiError.class)
                .hasMessage("MODEL_INVALID_RESPONSE").hasNoCause();
        verify(profiles).insertModelCall(eq(profile), eq(farm), anyString(), eq("MODEL_INVALID_RESPONSE"),
                anyLong(), anyInt(), isNull(), isNull(), isNull());
        // Success with a missing error field and an explicit JSON null have identical semantics.
        for (int i = 0; i < 2; i++) {
            Object value = invoke(purpose, farm, false);
            switch (purpose) {
                case "CHAT" -> assertThat(value).isEqualTo("sample");
                case "EMBEDDING" -> assertThat((float[]) value).containsExactly(1f, 0f);
                case "RERANK" -> assertThat(value).isEqualTo(List.of(new Ranked(0, 1.0)));
            }
        }
        verify(profiles, times(2)).insertModelCall(eq(profile), eq(farm), anyString(), eq("OK"),
                anyLong(), anyInt(), isNull(), isNull(), isNull());
    }

    private Object invoke(String purpose, UUID scope, boolean clinical) {
        return switch (purpose) {
            case "CHAT" -> models.chat(profile, scope, clinical, "sample");
            case "EMBEDDING" -> models.searchVector(profile, scope, clinical, "sample");
            case "RERANK" -> models.rerank(profile, scope, clinical, "sample", List.of("text"));
            default -> throw new AssertionError(purpose);
        };
    }
}
