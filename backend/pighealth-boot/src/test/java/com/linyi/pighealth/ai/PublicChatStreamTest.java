package com.linyi.pighealth.ai;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.linyi.pighealth.ai.integration.ModelEndpoints;
import com.linyi.pighealth.ai.integration.ModelTransport;
import com.linyi.pighealth.ai.mapper.ModelRegistryMapper;
import com.linyi.pighealth.ai.service.ModelRegistry;
import com.linyi.pighealth.system.exception.ApiError;
import com.linyi.pighealth.system.security.Access;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

class PublicChatStreamTest {
    private static final String FIRST = "data: {\"choices\":[{\"delta\":{\"content\":\"公开\"}}]}\n\n";
    private static final String STOP = """
            data: {"choices":[{"delta":{"content":"资料"},"finish_reason":"stop"}]}

            data: {"choices":[],"usage":{"prompt_tokens":7,"completion_tokens":3}}

            """;
    private final UUID id = UUID.randomUUID();
    private final ModelRegistryMapper mapper = mock(ModelRegistryMapper.class);
    private final ObjectMapper json = new ObjectMapper();
    private final Map<String, Object> profile = new HashMap<>();
    private final CountDownLatch release = new CountDownLatch(1);
    private final AtomicReference<JsonNode> payload = new AtomicReference<>();
    private HttpServer server;
    private ModelRegistry models;

    @BeforeEach
    void setup() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        String url = "http://127.0.0.1:" + server.getAddress().getPort() + "/chat";
        var routes = new ModelEndpoints(new MockEnvironment().withProperty("PIGHEALTH_MODEL_ENDPOINTS",
                "{\"LOCAL\":{\"CHAT\":\"" + url + "\",\"keyRequired\":false}}"), json);
        models = new ModelRegistry(mock(Access.class), mapper, routes, new ModelTransport(routes, json));
        profile.putAll(Map.of(
                "id", id, "enabled", true, "permittedScope", "PUBLIC", "purpose", "CHAT",
                "endpointRef", "LOCAL", "endpointUrl", url, "verifiedAt", Instant.now(),
                "modelName", "synthetic", "maxInputChars", 128, "timeoutSeconds", 5));
        when(mapper.findProfile(id, false)).thenReturn(List.of(profile));
    }

    private void serve(String remainder) {
        server.createContext("/chat", exchange -> {
            try (exchange) {
                payload.set(json.readTree(exchange.getRequestBody()));
                exchange.getResponseHeaders().set("Content-Type", "text/event-stream; charset=utf-8");
                exchange.sendResponseHeaders(200, 0);
                var out = exchange.getResponseBody();
                out.write(FIRST.getBytes(StandardCharsets.UTF_8));
                out.flush();
                try {
                    if (release.await(8, TimeUnit.SECONDS)) out.write(remainder.getBytes(StandardCharsets.UTF_8));
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                }
            }
        });
        server.start();
    }

    @AfterEach
    void close() {
        release.countDown();
        server.stop(0);
    }

    @Test
    void receivesFirstTextBeforeProviderFinishesOnTheCallerThreadAndMetersOnlyOnce() {
        serve(STOP + "data: [DONE]\n\n");
        var caller = Thread.currentThread();
        var parts = new ArrayList<String>();
        var full = models.streamPublicChat(id, "公开问题", delta -> {
            assertThat(Thread.currentThread()).isSameAs(caller);
            parts.add(delta);
            release.countDown();
        });
        assertThat(full).isEqualTo("公开资料");
        assertThat(parts).containsExactly("公开", "资料");
        assertThat(payload.get().path("stream").booleanValue()).isTrue();
        assertThat(payload.get().at("/stream_options/include_usage").booleanValue()).isTrue();
        verify(mapper).insertModelCall(eq(id), isNull(), eq("CHAT"), eq("OK"), anyLong(), eq(4),
                eq(7L), eq(3L), isNull());
    }

    @Test
    void noScopeOrConfigurationBypassOnStream() {
        serve("");
        release.countDown();
        profile.put("farmId", UUID.randomUUID());
        profile.put("permittedScope", "FARM");
        assertThatThrownBy(() -> models.streamPublicChat(id, "test", s -> {})).hasMessage("MODEL_SCOPE");
        profile.remove("farmId");
        profile.put("permittedScope", "CLINICAL");
        assertThatThrownBy(() -> models.streamPublicChat(id, "test", s -> {})).hasMessage("MODEL_SCOPE");
        profile.put("permittedScope", "PUBLIC");
        profile.remove("verifiedAt");
        assertThatThrownBy(() -> models.streamPublicChat(id, "test", s -> {})).hasMessage("PROBE_REQUIRED");
        profile.put("enabled", false);
        assertThatThrownBy(() -> models.streamPublicChat(id, "test", s -> {})).hasMessage("PROFILE_DISABLED");
        assertThat(payload.get()).isNull();
    }

    @Test
    void truncatedStreamEvenAfterStopIsNotASuccess() {
        serve(STOP);
        release.countDown();
        assertThatThrownBy(() -> models.streamPublicChat(id, "test", s -> {}))
                .hasMessage("MODEL_INCOMPLETE");
    }

    @Test
    void callerCancellationPropagatesUnchangedAndDiscardsPrivateMessage() {
        serve(STOP + "data: [DONE]\n\n");
        var revoked = new ApiError(409, "private synthetic reason");
        assertThatThrownBy(() -> models.streamPublicChat(id, "test", s -> { throw revoked; }))
                .isSameAs(revoked);
        verify(mapper).insertModelCall(eq(id), isNull(), eq("CHAT"), eq("MODEL_INTERRUPTED"),
                anyLong(), eq(4), isNull(), isNull(), isNull());
    }

    @Test
    void stalledResponseBodyRespectsTheOverallTimeout() {
        serve("");
        profile.put("timeoutSeconds", 1);
        assertThatThrownBy(() -> models.streamPublicChat(id, "test", s -> {})).hasMessage("MODEL_TIMEOUT");
    }
}
