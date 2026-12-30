package com.linyi.pighealth.ai;

import com.linyi.pighealth.ai.integration.ModelEndpoints;
import com.linyi.pighealth.ai.integration.ModelTransport;

import static org.assertj.core.api.Assertions.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.linyi.pighealth.system.exception.ApiError;
import com.sun.net.httpserver.HttpServer;

import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

class ModelEndpointsTest {
    private final ObjectMapper mapper = new ObjectMapper();

    private ModelEndpoints endpoints(String raw) {
        return new ModelEndpoints(
                new MockEnvironment().withProperty("PIGHEALTH_MODEL_ENDPOINTS", raw), mapper);
    }

    @Test
    void defaultsStayWithSelectedProviderAndNeverExposeKey() {
        var env = new MockEnvironment()
                .withProperty("PIGHEALTH_MODEL_ENDPOINTS", """
                        {"ONE":{"CHAT":"https://example.invalid/a"},"TWO":{"CHAT":"https://example.invalid/b"}}
                        """)
                .withProperty("PIGHEALTH_MODEL_DEFAULT_REF", "ONE")
                .withProperty("PIGHEALTH_MODEL_ONE_KEY", "fixture-secret")
                .withProperty("PIGHEALTH_MODEL_CHAT_NAME", "fixture-chat");
        var endpoints = new ModelEndpoints(env, mapper);
        assertThat(endpoints.options()).hasSize(2).allSatisfy(row -> {
            assertThat(row).containsEntry("defaultName", row.get("ref").equals("ONE") ? "fixture-chat" : "");
            assertThat(row.toString()).doesNotContain("fixture-secret");
        });
        env.setProperty("PIGHEALTH_MODEL_TIMEOUT_SECONDS", "121");
        assertThatThrownBy(endpoints::options).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void ambiguousConfigurationFailsWithoutDisclosingValues() {
        for (String entry :
                List.of(
                        "{}",
                        "{\"RERANk\":\"https://example.invalid/test\"}",
                        "{\"CHAT\":\"https://example.invalid/test\",\"keyRequired\":\"false\"}",
                        "{\"CHAT\":\"https://example.invalid/test\",\"CHAT\":\"https://example.invalid/other\"}",
                        "{\"CHAT\":\"https://example.invalid/test\",\"key\":\"private\"}",
                        "{\"CHAT\":\"https://example.invalid:65536/test\"}",
                        "{\"CHAT\":\"http://example.invalid/test\"}",
                        "{\"CHAT\":\"https://example.invalid/test?key=private\"}")) {
            assertThatThrownBy(() -> endpoints("{\"LOCAL\":" + entry + "}"))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessage("Invalid PIGHEALTH_MODEL_ENDPOINTS configuration")
                    .hasNoCause();
        }
        assertThatThrownBy(() -> endpoints("{} {}")).isInstanceOf(IllegalStateException.class);
        assertThat(endpoints("{}").options()).isEmpty();
    }

    @Test
    void separateCredentialsAndPartialRoutes() {
        var env =
                new MockEnvironment()
                        .withProperty(
                                "PIGHEALTH_MODEL_ENDPOINTS",
                                """
                                {"LOCAL":{"EMBEDDING":"http://127.0.0.1:8800/embed","keyRequired":false},
                                 "REMOTE":{"CHAT":"https://example.invalid/chat","RERANK":"https://example.invalid/rank"}}
                                """);
        var routes = new ModelEndpoints(env, mapper);
        assertThat(routes.options()).hasSize(3);
        assertThat(routes.configured(routes.resolve("LOCAL", "EMBEDDING"))).isTrue();
        assertThat(routes.configured(routes.resolve("REMOTE", "CHAT"))).isFalse();
        env.setProperty("PIGHEALTH_MODEL_REMOTE_KEY", "private-value");
        assertThat(routes.configured(routes.resolve("REMOTE", "RERANK"))).isTrue();
        assertThat(routes.options().toString()).doesNotContain("private-value");
        assertThatThrownBy(() -> routes.resolve("LOCAL", "CHAT")).isInstanceOf(ApiError.class);
    }

    @Test
    void malformedResponsesNeverBecomeSuccessfulResults() throws Exception {
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        try {
            for (String path : List.of("/extra", "/duplicate")) {
                server.createContext(
                        path,
                        exchange -> {
                            try (exchange) {
                                exchange.getRequestBody().readAllBytes();
                                var bytes =
                                        (path.equals("/extra")
                                                        ? "{\"data\":[]} {}"
                                                        : "{\"data\":[],\"data\":[]}")
                                                .getBytes(StandardCharsets.UTF_8);
                                exchange.sendResponseHeaders(200, bytes.length);
                                exchange.getResponseBody().write(bytes);
                            }
                        });
            }
            server.start();
            for (String path : List.of("/extra", "/duplicate")) {
                var config =
                        Map.of(
                                "LOCAL",
                                Map.of(
                                        "keyRequired",
                                        false,
                                        "EMBEDDING",
                                        "http://127.0.0.1:"
                                                + server.getAddress().getPort()
                                                + path));
                var routes = endpoints(mapper.writeValueAsString(config));
                var transport = new ModelTransport(routes, mapper);
                assertThatThrownBy(
                                () ->
                                        transport.send(
                                                routes.resolve("LOCAL", "EMBEDDING"), 3, Map.of()))
                        .isInstanceOf(ApiError.class)
                        .hasMessage("MODEL_INVALID_RESPONSE");
            }
        } finally {
            server.stop(0);
        }
    }
}
