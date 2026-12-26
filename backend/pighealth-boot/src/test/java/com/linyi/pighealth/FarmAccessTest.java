package com.linyi.pighealth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;

import com.fasterxml.jackson.databind.*;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpMethod;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

@SpringBootTest(properties = "jdocindex.directory=target/access-test-index")
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "PIGHEALTH_DB_TEST", matches = "true")
@Transactional
class FarmAccessTest {
    @Autowired com.linyi.pighealth.health.service.InspectionDispatch dispatch;

    @Autowired com.linyi.pighealth.knowledge.worker.IndexWorker indexWorker;

    static com.sun.net.httpserver.HttpServer provider;
    static final String providerKey = UUID.randomUUID().toString();

    @org.springframework.test.context.DynamicPropertySource
    static void modelEndpoints(org.springframework.test.context.DynamicPropertyRegistry registry)
            throws Exception {
        registry.add("PIGHEALTH_WECHAT_ONCE_KEY", () -> Base64.getEncoder().encodeToString(providerKey.replace("-","").getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        provider =
                com.sun.net.httpserver.HttpServer.create(
                        new java.net.InetSocketAddress("127.0.0.1", 0), 0);
        provider.createContext(
                "/",
                exchange -> {
                    try (exchange) {
                        if (!("Bearer " + providerKey)
                                .equals(exchange.getRequestHeaders().getFirst("Authorization"))) {
                            exchange.sendResponseHeaders(401, -1);
                            return;
                        }
                        var mapper = new ObjectMapper();
                        var input = mapper.readTree(exchange.getRequestBody());
                        String endpoint = exchange.getRequestURI().getPath();
                        if (input.toString().contains("scopefixture"))
                            evidenceRequests.put(endpoint, input);
                        if (endpoint.equals("/chat") && input.toString().contains("slowbody")) {
                            // Both phases fit the five-second timeout individually, but exceed it
                            // together.
                            try {
                                Thread.sleep(3000);
                                exchange.sendResponseHeaders(200, 2);
                                Thread.sleep(3000);
                                exchange.getResponseBody().write(new byte[] {123, 125});
                            } catch (InterruptedException interrupted) {
                                Thread.currentThread().interrupt();
                            }
                            return;
                        }
                        if (endpoint.equals("/rank") && input.toString().contains("rankfault")) {
                            exchange.sendResponseHeaders(503, -1);
                            return;
                        }
                        // 2^32 + 1 would overflow to a plausible second index on int conversion.
                        java.util.function.IntToLongFunction responseIndex =
                                "bad-index".equals(input.path("model").asText())
                                        ? i -> i == 1 ? 4294967297L : i
                                        : i -> i;
                        var payload =
                                switch (exchange.getRequestURI().getPath()) {
                                    case "/chat" -> syntheticChat(input);
                                    case "/embed" ->
                                            Map.of(
                                                    "data",
                                                    java.util.stream.IntStream.range(
                                                                    0, input.path("input").size())
                                                            .mapToObj(
                                                                    i ->
                                                                            Map.of(
                                                                                    "index",
                                                                                    responseIndex
                                                                                            .applyAsLong(
                                                                                                    i),
                                                                                    "embedding",
                                                                                    List.of(3, 4)))
                                                            .toList());
                                    default ->
                                            Map.of(
                                                    "results",
                                                    java.util.stream.IntStream.range(
                                                                    0,
                                                                    input.path("documents").size())
                                                            .mapToObj(
                                                                    i ->
                                                                            Map.of(
                                                                                    "index",
                                                                                    responseIndex
                                                                                            .applyAsLong(
                                                                                                    i),
                                                                                    "relevance_score",
                                                                                    i + 0.5))
                                                            .toList());
                                };
                        byte[] result = mapper.writeValueAsBytes(payload);
                        exchange.sendResponseHeaders(200, result.length);
                        exchange.getResponseBody().write(result);
                    }
                });
        provider.createContext(
                "/remind",
                exchange -> {
                    try (exchange) {
                        if (!("Bearer " + providerKey)
                                .equals(exchange.getRequestHeaders().getFirst("Authorization"))) {
                            exchange.sendResponseHeaders(401, -1);
                            return;
                        }
                        reminderKeys.add(exchange.getRequestHeaders().getFirst("Idempotency-Key"));
                        reminderBodies.add(
                                new String(
                                        exchange.getRequestBody().readAllBytes(),
                                        java.nio.charset.StandardCharsets.UTF_8));
                        exchange.sendResponseHeaders(reminderCode, -1);
                    }
                });
        provider.start();
        String url = "http://127.0.0.1:" + provider.getAddress().getPort();
        var config =
                new ObjectMapper()
                        .writeValueAsString(
                                Map.of(
                                        "LOCAL",
                                        Map.of(
                                                "CHAT",
                                                url + "/chat",
                                                "EMBEDDING",
                                                url + "/embed",
                                                "RERANK",
                                                url + "/rank")));
        registry.add("PIGHEALTH_MODEL_ENDPOINTS", () -> config);
        registry.add("PIGHEALTH_REMINDER_URL", () -> url + "/remind");
        registry.add("PIGHEALTH_REMINDER_KEY", () -> providerKey);
        registry.add("PIGHEALTH_MODEL_LOCAL_KEY", () -> providerKey);
    }

    @org.junit.jupiter.api.AfterAll
    static void stopProvider() {
        if (provider != null) provider.stop(0);
    }

    @Autowired com.linyi.pighealth.ai.service.ModelRegistry registry;
    @Autowired com.linyi.pighealth.ai.worker.AnswerWorker answerWorker;

    @Test
    void customProfiles() throws Exception {
        setup();
        sign("admin");
        var path = "/platform/model-profiles";
        for (String purpose : List.of("CHAT", "EMBEDDING", "RERANK")) {
            var input =
                    new HashMap<String, Object>(
                            Map.of(
                                    "code",
                                    purpose + suffix,
                                    "title",
                                    "local",
                                    "purpose",
                                    purpose,
                                    "endpointRef",
                                    "LOCAL",
                                    "modelName",
                                    "test",
                                    "modelRevision",
                                    "v1",
                                    "maxInputChars",
                                    120,
                                    "timeoutSeconds",
                                    5,
                                    "permittedScope",
                                    "PUBLIC"));
            if (purpose.equals("EMBEDDING")) input.put("dimensions", 2);
            UUID id = UUID.fromString(post(path, input).asText());
            String url = path + "/" + id;
            version = 1;
            send("POST", url + "/enable", Map.of(), 409);
            assertThat(post(url + "/probe", Map.of()).get("verifiedAt").isNull()).isFalse();
            version++;
            post(url + "/enable", Map.of());
            switch (purpose) {
                case "CHAT" ->
                        assertThat(registry.chat(id, null, false, "test"))
                                .isEqualTo("synthetic response");
                case "EMBEDDING" ->
                        assertThat(registry.embed(id, null, List.of("1", "2")).get(1))
                                .containsExactly(0.6f, 0.8f);
                case "RERANK" ->
                        assertThat(
                                        registry.rerank(id, null, false, "test", List.of("1", "2"))
                                                .getFirst()
                                                .index())
                                .isEqualTo(1);
            }
            if (purpose.equals("CHAT")) {
                assertThat(registry.rewrite(id,null,"follow-up")).isEqualTo("synthetic response");
                assertThat(send("GET",url+"/calls",null,200).toString()).contains("REWRITE");
            }
            assertThat(send("GET", url + "/calls", null, 200).toString())
                    .doesNotContain("synthetic response", providerKey);
            version++;
            post(url + "/disable", Map.of());
            assertThat(registry.available(id, null)).isFalse();
            if (purpose.equals("CHAT"))
                org.assertj.core.api.Assertions.assertThatThrownBy(() -> registry.rewrite(id,null,"follow-up"))
                        .isInstanceOf(com.linyi.pighealth.system.exception.ApiError.class);
            {
                var broken = new HashMap<>(input);
                broken.put("code", "bad" + purpose + suffix);
                broken.put("modelName", purpose.equals("CHAT") ? "truncated" : "bad-index");
                version = 1;
                var invalidUrl = path + "/" + post(path, broken).asText();
                assertThat(post(invalidUrl + "/probe", Map.of()).get("verifiedAt").isNull())
                        .isTrue();
                assertThat(send("GET", invalidUrl + "/calls", null, 200).at("/0/outcome").asText())
                        .isEqualTo(
                                purpose.equals("CHAT")
                                        ? "MODEL_INCOMPLETE"
                                        : "MODEL_INVALID_RESPONSE");
                version = 2;
                send("POST", invalidUrl + "/enable", Map.of(), 409);
            }
            if (purpose.equals("EMBEDDING")) {
                input.put("dimensions", 3);
                version = 1;
                var invalid = post(path, input).asText();
                var result = post(path + "/" + invalid + "/probe", Map.of());
                assertThat(result.get("verifiedAt").isNull()).isTrue();
                assertThat(result.get("revision").asInt()).isEqualTo(2);
            }
        }
        assertThat(send("GET", path, null, 200).toString()).doesNotContain(providerKey);
        sign("owner");
        send("GET", path, null, 403);
    }

    @Test
    void knowledgeScope() throws Exception {
        var f = fieldSetup();
        String path = f.path() + "/knowledge-bases";
        var body = Map.of("code", "PRIVATE", "title", "training", "audience", "VET");
        token = f.worker();
        send("POST", path, body, 403);
        token = f.owner();
        var base = post(path, body).asText();
        token = f.vet();
        send("GET", path + "/" + base + "/revisions", null, 403);
        token = f.owner();
        send("GET", "/platform/knowledge-bases", null, 403);
        send(
                "POST",
                path + "/" + base + "/revisions",
                Map.of("fileId", UUID.randomUUID(), "sourceKey", "A", "title", "sample"),
                404);
    }

    @Test
    @EnabledIfEnvironmentVariable(named = "PIGHEALTH_INGEST_TEST", matches = "true")
    void originalPreviewRetainsManagerAndIndependentReviewerScope() throws Exception {
        var f = fieldSetup();
        token = f.owner();
        epoch = 2;
        var data = "# 原件核验\nsynthetic knowledge attachment".getBytes(java.nio.charset.StandardCharsets.UTF_8);
        var file = new org.springframework.mock.web.MockMultipartFile("file", "original.md", "text/markdown", data);
        var upload = mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                .multipart("/api/v1" + f.path() + "/files").file(file).param("knowledge", "true")
                .header("Authorization", "Bearer " + token)
                .header("X-Context-Version", epoch).header("Idempotency-Key", UUID.randomUUID()))
                .andReturn().getResponse();
        assertThat(upload.getStatus()).isEqualTo(200);
        var fileId = json.readTree(upload.getContentAsByteArray()).get("id").asText();
        String path = f.path() + "/knowledge-files/" + fileId + "/content";
        originalBytes(path, true, 200, data);
        originalBytes(path, false, 200, data);
        token = f.worker();
        originalBytes(path, true, 403, null);
        originalBytes(path, false, 403, null);
        token = f.owner();
        epoch = 999;
        originalBytes(path, true, 409, null);
        epoch = 2;
        var base = post(f.path() + "/knowledge-bases", Map.of(
                "code", "PREVIEW" + suffix, "title", "preview fixture", "audience", "VET")).asText();
        var job = send("POST", f.path() + "/knowledge-bases/" + base + "/revisions", Map.of(
                "fileId", fileId, "sourceKey", "preview", "title", "preview fixture"), 202);
        indexWorker.tick();
        var current = send("GET", f.path() + "/index-jobs/" + job.get("jobId").asText(), null, 200);
        assertThat(current.get("state").asText()).isEqualTo("SUCCEEDED");
        String revision = f.path() + "/revisions/" + current.get("revisionId").asText();
        String reviewer = send("GET", revision + "/reviewers", null, 200).get(0).get("id").asText();
        version = current.get("revisionVersion").asInt();
        String assignment = "/review-assignments/" + post(revision + "/review-assignments", Map.of(
                "reviewerId", reviewer, "expiresAt", java.time.OffsetDateTime.now().plusDays(1).toString())).asText();
        token = f.worker();
        originalBytes(assignment + "/original", true, 404, null);
        token = f.vet();
        originalBytes(assignment + "/original", true, 200, data);
        originalBytes(assignment + "/original", false, 200, data);
        originalBytes(path, true, 403, null);
        epoch = 999;
        originalBytes(assignment + "/original", true, 409, null);
    }

    private void originalBytes(String path, boolean preview, int expected, byte[] bytes) throws Exception {
        var response = mvc.perform(request(HttpMethod.GET, "/api/v1" + path)
                .param("preview", Boolean.toString(preview))
                .param("encoding", "base64")
                .header("Authorization", "Bearer " + token)
                .header("X-Context-Version", epoch)).andReturn().getResponse();
        assertThat(response.getStatus()).as(path).isEqualTo(expected);
        if (expected == 200) {
            if (preview) {
                assertThat(response.getContentType()).startsWith("application/json");
                assertThat(response.getHeader("Content-Disposition")).isNull();
                var original = json.readTree(response.getContentAsByteArray());
                assertThat(original.get("contentType").asText()).isEqualTo("text/plain");
                assertThat(Base64.getDecoder().decode(original.get("data").asText())).isEqualTo(bytes);
                assertThat(original.get("sha256").asText()).isEqualTo(java.util.HexFormat.of().formatHex(
                        java.security.MessageDigest.getInstance("SHA-256").digest(bytes)));
                var raw = mvc.perform(request(HttpMethod.GET, "/api/v1" + path)
                        .param("preview", "true").header("Authorization", "Bearer " + token)
                        .header("X-Context-Version", epoch)).andReturn().getResponse();
                assertThat(raw.getStatus()).isEqualTo(200);
                assertThat(raw.getContentType()).startsWith("text/plain");
                assertThat(raw.getHeader("Content-Disposition")).isNull();
                assertThat(raw.getContentAsByteArray()).isEqualTo(bytes);
            } else {
                assertThat(response.getContentAsByteArray()).isEqualTo(bytes);
                assertThat(response.getContentType()).startsWith("application/octet-stream");
                assertThat(response.getHeader("Content-Disposition")).startsWith("attachment");
            }
            assertThat(response.getHeader("Cache-Control")).contains("no-store");
            assertThat(response.getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
            assertThat(response.getHeader("Content-Security-Policy")).contains("sandbox", "default-src 'none'");
        }
    }

    @Test
    @EnabledIfEnvironmentVariable(named = "PIGHEALTH_INGEST_TEST", matches = "true")
    void documentLifecycle() throws Exception {
        setup();
        sign("admin");
        var base =
                post(
                                "/platform/knowledge-bases",
                                Map.of(
                                        "code",
                                        "LIB" + suffix,
                                        "title",
                                        "reference",
                                        "audience",
                                        "ALL"))
                        .asText();
        var file =
                new org.springframework.mock.web.MockMultipartFile(
                        "file",
                        "check.txt",
                        "text/plain",
                        "Synthetic log 2806. 测试文档。"
                                .getBytes(java.nio.charset.StandardCharsets.UTF_8));
        var upload =
                org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart(
                                "/api/v1/platform/files")
                        .file(file)
                        .param("knowledge", "true")
                        .header("Authorization", "Bearer " + token)
                        .header("X-Context-Version", epoch)
                        .header("Idempotency-Key", UUID.randomUUID());
        var response = mvc.perform(upload).andReturn().getResponse();
        assertThat(response.getStatus()).isEqualTo(200);
        String fileId = json.readTree(response.getContentAsByteArray()).get("id").asText();
        String path = "/platform/knowledge-bases/" + base + "/revisions";
        var input = Map.of("fileId", fileId, "sourceKey", "guide", "title", "fixture");
        var job = send("POST", path, input, 202);
        assertThat(send("POST", path, input, 202).get("jobId")).isEqualTo(job.get("jobId"));
        UUID jobId = UUID.fromString(job.get("jobId").asText());
        db.update(
                "update index_job set state='RUNNING',lease_until=now()-interval '1"
                        + " second',worker_id=gen_random_uuid() where id=?",
                jobId);
        indexWorker.tick();
        String status = "/platform/index-jobs/" + jobId;
        var failed = send("GET", status, null, 200);
        var row = send("GET", path, null, 200).get(0);
        String metadata = "/platform/knowledge-revisions/"+row.path("revisionId").asText()+"/metadata";
        version = row.path("revisionVersion").asInt();
        var topic = Map.of("topic","Synthetic","validUntil","2001-01-01");
        send("POST",metadata,topic,200);
        send("POST",metadata,topic,412);
        assertThat(send("GET",path,null,200).at("/0/expired").asBoolean()).isTrue();
        version++;
        send("POST",metadata,Map.of("topic","Synthetic","validUntil","2099-01-01"),412);
        assertThat(failed.get("errorCode").asText()).isEqualTo("WORKER_LOST");
        var entry =
                send("GET", "/platform/failures?kind=DOCUMENT&id=" + jobId, null, 200)
                        .at("/items/0");
        assertThat(entry.path("retryable").asBoolean()).isTrue();
        assertThat(entry.path("scope").asText()).isEqualTo("PUBLIC");
        assertThat(entry.toString())
                .doesNotContain("fixture", "check.txt", "fileId", "farmId", "revisionId");
        version = failed.get("rowVersion").asInt();
        var retry = send("POST", status + "/retry", Map.of(), 202);
        indexWorker.tick();
        var result = send("GET", "/platform/index-jobs/" + retry.get("jobId").asText(), null, 200);
        assertThat(result.get("status").asText())
                .as(result.path("errorCode").asText())
                .isEqualTo("PENDING_REVIEW");
        assertThat(result.at("/chunks/0/body").asText()).contains("2806");
        assertThat(result.get("history").size()).isEqualTo(2);
        send("POST", status + "/retry", Map.of(), 409);
        assertThat(send("GET", status, null, 200).get("retryable").asBoolean()).isFalse();
        assertThat(
                        send("GET", "/platform/failures?kind=DOCUMENT&id=" + jobId, null, 200)
                                .path("items")
                                .size())
                .isZero();
        assertThat(result.get("report").asText()).contains("inputSha256");
        var queue = send("GET", path, null, 200);
        assertThat(queue.size()).isOne();
        assertThat(queue.at("/0/liveRevision").isBoolean()).isTrue();
        assertThat(queue.at("/0/liveRevision").asBoolean()).isFalse();
        assertThat(queue.at("/0/reviewOverdue").asBoolean(true)).isFalse();
        assertThat(queue.get(0).has("report")).isFalse();
        assertThat(queue.get(0).has("markdown")).isFalse();
    }

    @Test
    @EnabledIfEnvironmentVariable(named = "PIGHEALTH_INGEST_TEST", matches = "true")
    void privatePublication() throws Exception {
        publication(false);
    }

    @Test
    @EnabledIfEnvironmentVariable(named = "PIGHEALTH_INGEST_TEST", matches = "true")
    void catalogPublication() throws Exception {
        publication(true);
    }

    static final Map<String, JsonNode> evidenceRequests =
            new java.util.concurrent.ConcurrentHashMap<>();

    static Object syntheticChat(JsonNode input) {
        var prompt = input.at("/messages/0/content").asText();
        var reply = new java.util.HashMap<String, Object>();
        reply.put("content", syntheticReply(input));
        var choice = new java.util.HashMap<String, Object>();
        choice.put("message", reply);
        if ("truncated".equals(input.path("model").asText())) choice.put("finish_reason", "length");
        for (var reason : List.of("length", "content_filter", "stop", "tool_calls")) {
            if (prompt.contains("\"question\":\"scopefixture " + reason + "\""))
                choice.put("finish_reason", reason);
        }
        if (prompt.contains("\"question\":\"scopefixture refusal\""))
            reply.put("refusal", "synthetic");
        return Map.of("choices", List.of(choice));
    }

    static String syntheticReply(JsonNode input) {
        var prompt = input.at("/messages/0/content").asText();
        if (prompt.contains("malformed")) return "bad [D1] [Kx]";
        if (prompt.contains("badcite")) return "bad [D1] [K9]";
        if (prompt.contains("\"key\":\"D1\"")) {
            if (prompt.contains("scopefixture") && prompt.contains("\"key\":\"K2\""))
                return "combined [D1] [K1] [K2]";
            return prompt.contains("token1") ? "case summary [D1] [K1]" : "case summary [D1]";
        }
        return prompt.contains("token1") ? "sample [K1]" : "synthetic response";
    }

    @Test
    @EnabledIfEnvironmentVariable(named = "PIGHEALTH_INGEST_TEST", matches = "true")
    void publishedReindex() throws Exception {
        var f = fieldSetup();
        db.update(
                "insert into account(login_norm,password_hash,admin) select ?,password_hash,true"
                        + " from account where login_norm=?",
                "editor" + suffix,
                "admin" + suffix);
        sign("editor");
        var embed = liveProfile("EMBEDDING", f.farm());
        token = f.owner();
        epoch = 2;
        var doc = publishMarker(f.path(), "onlyalpha", f.vet(), 2, null);
        var detail =
                f.path()
                        + "/index-jobs/"
                        + db.queryForObject(
                                "select id from index_job where revision_id=?::uuid",
                                UUID.class,
                                doc.revision);
        var original = send("GET", detail, null, 200);
        int revisionVersion = original.path("revisionVersion").asInt();
        version = revisionVersion;
        var tests = f.path() + "/retrieval-tests";
        var failed =
                post(
                        tests,
                        Map.of(
                                "revisionId",
                                doc.revision,
                                "query",
                                "missingword",
                                "expectedOrdinal",
                                0));
        assertThat(failed.path("passed").asBoolean()).isFalse();
        var unchanged = send("GET", detail, null, 200);
        assertThat(unchanged.path("activeBuildId").asText()).isEqualTo(doc.build);
        assertThat(unchanged.path("candidateId").isNull()).isTrue();
        var probe =
                Map.of(
                        "revisionId",
                        doc.revision,
                        "query",
                        "scopefixture",
                        "expectedOrdinal",
                        0,
                        "embeddingProfileId",
                        embed);
        var tested = post(tests, probe);
        var candidate = tested.path("buildId").asText();
        var comparison = json.readTree(tested.get("comparison").asText());
        assertThat(comparison.at("/candidate/buildId").asText()).isEqualTo(candidate);
        assertThat(comparison.at("/live/buildId").asText()).isEqualTo(doc.build);
        assertThat(comparison.at("/candidate/position").asInt()).isOne();
        var ready = send("GET", detail, null, 200);
        assertThat(ready.path("candidateEmbeddingId").asText()).isEqualTo(embed);
        assertThat(ready.path("activeBuildId").asText()).isEqualTo(doc.build);
        var request =
                new HashMap<>(
                        Map.of(
                                "revisionId",
                                doc.revision,
                                "expectedActiveBuildId",
                                doc.build,
                                "buildId",
                                candidate,
                                "reason",
                                "profile upgrade"));
        version = doc.version;
        var url = doc.source + "/reindex";
        token = f.worker();
        send("POST", url, request, 403);
        token = f.owner();
        send("POST", doc.source + "/rollback", request, 409);
        send("POST", url, request, 202);
        send("POST", url, request, 412);
        version++;
        send("POST", url, request, 409);
        var active = send("GET", detail, null, 200);
        assertThat(active.path("revisionVersion").asInt()).isEqualTo(revisionVersion);
        assertThat(active.path("status").asText()).isEqualTo("PUBLISHED");
        assertThat(active.path("activeEmbeddingId").asText()).isEqualTo(embed);
        assertThat(active.path("candidateId").isNull()).isTrue();
        assertThat(send("GET", doc.source + "/history", null, 200).at("/0/action").asText())
                .isEqualTo("REINDEX");
        var experiments = f.path() + "/retrieval-experiments";
        var chunk = send("GET", experiments + "/labels", null, 200).at("/0/id").asText();
        var report =
                experiments
                        + "/"
                        + post(
                                        experiments,
                                        Map.of(
                                                "synthetic",
                                                true,
                                                "profileId",
                                                embed,
                                                "labels",
                                                List.of(
                                                        Map.of(
                                                                "query",
                                                                "scopefixture",
                                                                "chunkId",
                                                                chunk))))
                                .asText();
        publishMarker(f.path(), "extra", f.vet(), 2, embed);
        send("GET", report, null, 200);
        evidenceRequests.clear();
        send("POST", report + "/repeat", Map.of("synthetic", true), 409);
        assertThat(evidenceRequests).isEmpty();
        String visibility = "select count(*) from published_knowledge where revision_id=?::uuid";
        assertThat(db.queryForObject(visibility,Integer.class,doc.revision)).isOne();
        version=revisionVersion;
        String metadata=f.path()+"/knowledge-revisions/"+doc.revision+"/metadata";
        var expired=Map.of("topic","QA","validUntil","2000-01-01");
        token=f.worker();
        send("POST",metadata,expired,403);
        token=f.owner();
        send("POST",metadata,expired,200);
        assertThat(db.queryForObject(visibility,Integer.class,doc.revision)).isZero();
        String assignmentPath = f.path() + "/revisions/" + doc.revision + "/review-assignments";
        var reviewer = db.queryForObject("select id from account where login_norm=?", UUID.class, "admin" + suffix);
        var renewal = new HashMap<String, Object>();
        renewal.put("reviewerId", reviewer);
        renewal.put("expiresAt", java.time.OffsetDateTime.now().plusDays(1).toString());
        version = send("GET", detail, null, 200).get("revisionVersion").asInt();
        send("POST", assignmentPath, renewal, 409);
        renewal.put("renewalUntil", "2001-01-01");
        send("POST", assignmentPath, renewal, 422);
        renewal.put("renewalUntil", "2099-01-01");
        var assignmentPath2 = "/review-assignments/" + post(assignmentPath, renewal).asText();
        send("POST", assignmentPath, renewal, 412);
        token = f.vet();
        var materials = send("GET", assignmentPath2 + "/materials", null, 200);
        assertThat(materials.path("renewalUntil").asText()).isEqualTo("2099-01-01");
        assertThat(db.queryForObject(visibility,Integer.class,doc.revision)).isZero();
        version = materials.get("rowVersion").asInt();
        post(assignmentPath2 + "/decisions", Map.of("decision", "APPROVE", "reason", "renewed",
                "manifestDigest", materials.get("manifestDigest").asText(),
                "reportDigest", materials.get("reportDigest").asText()));
        token = f.owner();
        var renewed = send("GET", detail, null, 200);
        assertThat(renewed.get("status").asText()).isEqualTo("APPROVED");
        assertThat(renewed.get("expired").asBoolean()).isFalse();
        assertThat(db.queryForObject("select count(*) from document_review where revision_id=?::uuid",
                Integer.class, doc.revision)).isEqualTo(2);
        assertThat(db.queryForObject(visibility,Integer.class,doc.revision)).isZero();
        version = renewed.get("revisionVersion").asInt();
        var replacement = post(f.path() + "/retrieval-tests", Map.of("revisionId", doc.revision,
                "query","scopefixture","expectedOrdinal",0)).get("buildId").asText();
        version = renewed.get("sourceVersion").asInt();
        send("POST", doc.source + "/rollback", Map.of("revisionId", doc.revision,
                "reason", "renewed", "buildId", replacement), 202);
        assertThat(db.queryForObject(visibility,Integer.class,doc.revision)).isOne();
    }

    @Test
    @EnabledIfEnvironmentVariable(named = "PIGHEALTH_INGEST_TEST", matches = "true")
    void modelFaults() throws Exception {
        var f = fieldSetup();
        var incident = claim(f);
        post(incident + "/open-case", Map.of("reason", "check"));
        var caseId = send("GET", f.path() + "/casebook", null, 200).at("/0/id").asText();
        db.update(
                "insert into account(login_norm,password_hash,admin) select ?,password_hash,true"
                        + " from account where login_norm=?",
                "editor" + suffix,
                "admin" + suffix);
        var editor = sign("editor");
        var chat = liveProfile("CHAT", f.farm());
        var backup = liveProfile("CHAT", f.farm());
        var embed = liveProfile("EMBEDDING", f.farm());
        var rank = liveProfile("RERANK", f.farm());
        token = f.owner();
        epoch = 2;
        publishMarker(f.path(), "onlyalpha", f.vet(), 2, embed);
        token = f.vet();
        var thread =
                post(f.path() + "/conversations", Map.of("title", "faults", "caseId", caseId))
                        .asText();
        var path = f.path() + "/conversations/" + thread + "/answers";
        for (String mode :
                List.of(
                        "length",
                        "content_filter",
                        "refusal",
                        "tool_calls",
                        "stop",
                        "badcite",
                        "malformed",
                        "rankfault",
                        "slowbody",
                        "disabled")) {
            var options =
                    Map.of(
                            "question",
                            "scopefixture " + mode,
                            "chatProfileId",
                            chat,
                            "embeddingProfileId",
                            embed,
                            "rerankProfileId",
                            rank);
            var run = send("POST", path, options, 202);
            if (mode.equals("disabled")) {
                token = editor;
                epoch = 1;
                for (var model : List.of(chat, embed, rank)) {
                    version = 3;
                    post("/platform/model-profiles/" + model + "/disable", Map.of());
                }
                token = f.vet();
                epoch = 2;
            }
            evidenceRequests.clear();
            answerWorker.tick();
            var response =
                    send("GET", f.path() + "/answer-runs/" + run.path("runId").asText(), null, 200);
            switch (mode) {
                case "stop" -> assertThat(response.path("status").asText()).isEqualTo("COMPLETED");
                case "slowbody", "length", "content_filter", "refusal", "tool_calls" -> {
                    assertThat(response.path("status").asText()).isEqualTo("FAILED");
                    assertThat(response.path("errorCode").asText())
                            .isEqualTo(
                                    switch (mode) {
                                        case "slowbody" -> "MODEL_TIMEOUT";
                                        case "content_filter", "refusal" -> "MODEL_FILTERED";
                                        default -> "MODEL_INCOMPLETE";
                                    });
                    assertThat(response.path("citationKeys").asText()).contains("D1", "K1");
                    assertThat(response.path("body").asText("")).isEmpty();
                }
                case "disabled" -> {
                    assertThat(response.path("status").asText()).isEqualTo("FAILED");
                    assertThat(response.path("errorCode").asText()).isEqualTo("PROFILE_DISABLED");
                    assertThat(evidenceRequests).isEmpty();
                    send("POST", path, options, 409);
                    var failedId = run.path("runId").asText();
                    assertThat(response.path("chatLabel").asText()).isEqualTo("local V1");
                    assertThat(response.path("embeddingLabel").asText()).isEqualTo("local V1");
                    assertThat(response.path("rerankLabel").asText()).isEqualTo("local V1");
                    var log =
                            send(
                                    "GET",
                                    f.path() + "/conversations/" + thread + "/messages",
                                    null,
                                    200);
                    var original = log.get(log.size() - 2);
                    assertThat(original.path("id").asText())
                            .isEqualTo(response.path("replyTo").asText());
                    assertThat(original.path("body").asText()).isEqualTo(options.get("question"));
                    var retry =
                            send(
                                    "POST",
                                    path,
                                    Map.of(
                                            "question",
                                            original.path("body").asText(),
                                            "chatProfileId",
                                            backup),
                                    202);
                    answerWorker.tick();
                    var repeated =
                            send(
                                    "GET",
                                    f.path() + "/answer-runs/" + retry.path("runId").asText(),
                                    null,
                                    200);
                    assertThat(repeated.path("status").asText()).isEqualTo("COMPLETED");
                    assertThat(repeated.path("chatLabel").asText()).isEqualTo("local V2");
                    assertThat(repeated.path("chatProfileId").asText()).isEqualTo(backup);
                    assertThat(repeated.path("replyTo").asText())
                            .isNotEqualTo(original.path("id").asText());
                    assertThat(evidenceRequests.keySet()).containsExactly("/chat");
                    assertThat(
                                    send("GET", f.path() + "/answer-runs/" + failedId, null, 200)
                                            .path("status")
                                            .asText())
                            .isEqualTo("FAILED");
                    assertThat(send("GET", f.path() + "/casebook", null, 200).toString())
                            .contains(caseId);
                }
                case "badcite", "malformed" ->
                        assertThat(response.path("status").asText()).isEqualTo("REFUSED");
                case "rankfault" -> {
                    assertThat(response.path("status").asText()).isEqualTo("COMPLETED");
                    assertThat(response.path("warnings").asText()).contains("RERANK_UNAVAILABLE");
                    assertThat(evidenceRequests.keySet()).contains("/rank", "/chat");
                }
            }
        }
        evidenceRequests.clear();
    }

    @Test
    @EnabledIfEnvironmentVariable(named = "PIGHEALTH_INGEST_TEST", matches = "true")
    void mixedEvidence() throws Exception {
        var f = fieldSetup();
        var incident = claim(f);
        post(incident + "/open-case", Map.of("reason", "check"));
        var caseId = send("GET", f.path() + "/casebook", null, 200).at("/0/id").asText();
        db.update(
                "insert into account(login_norm,password_hash,admin) select ?,password_hash,true"
                        + " from account where login_norm=?",
                "editor" + suffix,
                "admin" + suffix);
        var editor = sign("editor");
        var chat = liveProfile("CHAT", f.farm());
        var embed = liveProfile("EMBEDDING", f.farm());
        var rank = liveProfile("RERANK", f.farm());
        var b = register("B");
        var other = b.path("id").asText();
        publishMarker("/platform", "commonmark", f.vet(), 2, null);
        token = f.owner();
        epoch = 2;
        var local = publishMarker(f.path(), "onlyalpha", f.vet(), 2, embed);
        token = editor;
        epoch = 1;
        var privateFailure =
                db.queryForObject(
                        "insert into"
                            + " index_job(farm_id,revision_id,attempt,state,error_code,finished_at)"
                            + " values(?::uuid,?::uuid,2,'FAILED','onlyalpha internal"
                            + " detail',now()) returning id",
                        UUID.class,
                        f.farm(),
                        local.revision);
        var failure =
                send("GET", "/platform/failures?kind=DOCUMENT&id=" + privateFailure, null, 200)
                        .at("/items/0");
        assertThat(failure.path("scope").asText()).isEqualTo("PRIVATE");
        assertThat(failure.path("errorCode").asText()).isEqualTo("OTHER");
        assertThat(failure.path("retryable").asBoolean()).isFalse();
        assertThat(failure.toString())
                .doesNotContain(f.farm(), local.revision, local.fileId, "onlyalpha");
        send("POST", "/platform/index-jobs/" + privateFailure + "/retry", Map.of(), 404);
        send("GET", "/platform/knowledge-files/" + local.fileId + "/content", null, 404);
        send("GET", f.path() + "/knowledge-files/" + local.fileId + "/content", null, 404);
        send("GET", f.path() + "/cases/" + caseId, null, 404);
        token = f.owner();
        epoch = 2;
        accept(b);
        select(other);
        version = 1;
        String beta = "/farms/" + other;
        String house = post(beta + "/houses", Map.of("code", "B", "name", "house")).asText();
        var invite =
                post(
                        beta + "/invitations",
                        Map.of(
                                "targetIdentity",
                                "admin" + suffix,
                                "vetVerified",
                                true,
                                "bindings",
                                List.of(Map.of("role", "VET", "houseId", house))));
        token = f.vet();
        epoch = 2;
        accept(invite);
        select(other);
        token = f.owner();
        publishMarker(beta, "onlybeta", f.vet(), 3, null);
        token = f.vet();
        select(f.farm());
        var query = Map.of("query", "scopefixture", "publicOnly", false);
        assertThat(post(f.path() + "/knowledge-search", query).toString())
                .contains("onlyalpha", "commonmark")
                .doesNotContain("onlybeta");
        evidenceRequests.clear();
        var ordinary =
                post(
                        f.path() + "/knowledge-search",
                        Map.of(
                                "query",
                                "scopefixture",
                                "publicOnly",
                                false,
                                "embeddingProfileId",
                                embed,
                                "rerankProfileId",
                                rank));
        assertThat(ordinary.toString())
                .contains("onlyalpha", "commonmark", "EMBEDDING_UNAVAILABLE", "RERANK_UNAVAILABLE")
                .doesNotContain("onlybeta");
        assertThat(evidenceRequests).isEmpty();
        var thread =
                post(
                                f.path() + "/conversations",
                                Map.of("title", "case retrieval", "caseId", caseId))
                        .asText();
        String messages = "/conversations/" + thread + "/messages";
        evidenceRequests.clear();
        var run =
                send(
                        "POST",
                        f.path() + "/conversations/" + thread + "/answers",
                        Map.of(
                                "question",
                                "scopefixture",
                                "chatProfileId",
                                chat,
                                "embeddingProfileId",
                                embed,
                                "rerankProfileId",
                                rank),
                        202);
        answerWorker.tick();
        String result = "/answer-runs/" + run.path("runId").asText();
        var answer = send("GET", f.path() + result, null, 200);
        assertThat(answer.path("status").asText())
                .as(answer.path("errorCode").asText())
                .isEqualTo("COMPLETED");
        assertThat(answer.path("warnings").asText()).contains("PARTIAL_INDEX");
        assertThat(evidenceRequests.keySet()).contains("/embed", "/rank", "/chat");
        for (var route : List.of("/rank", "/chat"))
            assertThat(evidenceRequests.get(route).toString())
                    .contains("onlyalpha", "commonmark")
                    .doesNotContain("onlybeta");
        assertThat(evidenceRequests.get("/embed").toString()).doesNotContain("onlybeta");
        evidenceRequests.clear();
        var msg = run.path("messageId").asText();
        String citations = "/messages/" + msg + "/citations/";
        String privateKey = null;
        var bodies = new ArrayList<String>();
        for (String key : List.of("K1", "K2")) {
            var citation = send("GET", f.path() + citations + key, null, 200);
            bodies.add(citation.path("body").asText());
            assertThat(citation.path("ranges").asText()).isNotBlank();
            assertThat(citation.path("archived").asBoolean()).isFalse();
            if (citation.path("body").asText().contains("onlyalpha")) {
                privateKey = key;
                assertThat(citation.path("retrieval").asText()).isEqualTo("BOTH");
            } else assertThat(citation.path("retrieval").asText()).isEqualTo("BM25");
        }
        assertThat(bodies.toString())
                .contains("onlyalpha", "commonmark")
                .doesNotContain("onlybeta");
        assertThat(privateKey).isNotNull();
        String casePath = f.path() + "/cases/" + caseId;
        version = 1;
        var draft = Map.of(
                "messageId", msg, "selectedEvidence", List.of("D1", "K1", "K2"),
                "editedText", "reviewed [D1] [K1] [K2]", "confirmed", true);
        // Simulate a day boundary on this fixture's private revision without changing the clock.
        String citationPath = f.path() + citations + privateKey;
        var source = send("GET", citationPath, null, 200);
        var revisionId = UUID.fromString(source.get("revisionId").asText());
        String validity = "update document_revision set valid_until="
                + "(statement_timestamp() at time zone 'Asia/Shanghai')::date - ? where id=?";
        assertThat(db.update(validity, 1, revisionId)).isOne();
        var historical = send("GET", citationPath, null, 200);
        assertThat(historical.get("expired").booleanValue()).isTrue();
        assertThat(historical.get("archived").booleanValue()).isFalse();
        assertThat(historical.get("body")).isEqualTo(source.get("body"));
        assertThat(send("POST", casePath + "/adoptions", draft, 409).path("code").asText())
                .isEqualTo("EVIDENCE_CHANGED");
        assertThat(db.queryForObject("select count(*) from case_adoption where message_id=?",
                Long.class, UUID.fromString(msg))).isZero();
        assertThat(db.update(validity, 0, revisionId)).isOne();
        assertThat(send("GET", citationPath, null, 200).get("expired").booleanValue()).isFalse();
        post(casePath + "/adoptions", draft);
        var detail = send("GET", casePath, null, 200);
        assertThat(detail.at("/notes/0/kind").asText()).isEqualTo("AI_DRAFT");
        assertThat(detail.path("plans").size()).isZero();
        select(other);
        assertThat(post(beta + "/knowledge-search", query).toString())
                .contains("onlybeta", "commonmark")
                .doesNotContain("onlyalpha");
        for (var resource : List.of(messages, result, citations + privateKey, citations + "D1")) {
            send("GET", beta + resource, null, 404);
            send("GET", f.path() + resource, null, 404);
        }
        token = f.owner();
        epoch = 3;
        select(f.farm());
        version = local.version;
        send(
                "POST",
                local.source + "/withdraw",
                Map.of(
                        "revisionId",
                        local.revision,
                        "expectedActiveBuildId",
                        local.build,
                        "reason",
                        "withdraw"),
                202);
        token = f.vet();
        epoch = 5;
        select(f.farm());
        send("GET", f.path() + citations + privateKey, null, 404);
        var hidden = send("GET", f.path() + result, null, 200);
        assertThat(hidden.path("hidden").asBoolean()).isTrue();
        assertThat(hidden.path("body").isNull()).isTrue();
        assertThat(send("GET", f.path() + messages, null, 200).toString())
                .doesNotContain("combined [D1]", "onlyalpha", "onlybeta");
        assertThat(
                        db.queryForObject(
                                "select count(*) from notification where recipient=(select id from"
                                        + " account where login_norm=?) and event like"
                                        + " 'ADOPTION_RECHECK_%'",
                                Integer.class, "admin" + suffix))
                .isOne();
        assertThat(send("GET", casePath, null, 200).at("/notes/0/needsReview").asBoolean())
                .isTrue();
        assertThat(post(f.path() + "/knowledge-search", query).toString())
                .contains("commonmark")
                .doesNotContain("onlyalpha", "onlybeta");
        for (var entry :
                Map.of(
                                f.path() + "/revisions/" + local.revision + "/review-assignments",
                                "owner",
                                local.assignment + "/decisions",
                                "admin",
                                local.source + "/publish",
                                "owner",
                                local.source + "/withdraw",
                                "owner",
                                casePath + "/adoptions",
                                "admin")
                        .entrySet()) {
            assertThat(
                            db.queryForList(
                                    "select a.login_norm from audit_event e join account a on"
                                        + " a.id=e.actor where e.action=? and e.outcome='SUCCESS'",
                                    String.class,
                                    "POST /api/v1" + entry.getKey()))
                    .as(entry.getKey())
                    .containsExactly(entry.getValue() + suffix);
        }
    }

    record Marker(
            String source,
            String revision,
            String build,
            int version,
            String fileId,
            String assignment) {}

    Marker publishMarker(
            String path, String marker, String reviewer, int reviewerEpoch, String embed)
            throws Exception {
        var manager = token;
        int managerEpoch = epoch;
        var library =
                post(
                                path + "/knowledge-bases",
                                Map.of(
                                        "code",
                                        "LIB" + UUID.randomUUID().toString().substring(0, 8),
                                        "title",
                                        marker,
                                        "audience",
                                        path.equals("/platform") ? "ALL" : "VET"))
                        .asText();
        var file =
                new org.springframework.mock.web.MockMultipartFile(
                        "file",
                        "test.txt",
                        "text/plain",
                        ("scopefixture " + marker)
                                .getBytes(java.nio.charset.StandardCharsets.UTF_8));
        var req =
                org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart(
                                "/api/v1" + path + "/files")
                        .file(file)
                        .param("knowledge", "true")
                        .header("Authorization", "Bearer " + token)
                        .header("X-Context-Version", epoch)
                        .header("Idempotency-Key", UUID.randomUUID());
        String fileId =
                json.readTree(mvc.perform(req).andReturn().getResponse().getContentAsByteArray())
                        .get("id")
                        .asText();
        var job =
                send(
                        "POST",
                        path + "/knowledge-bases/" + library + "/revisions",
                        Map.of("fileId", fileId, "sourceKey", "same", "title", marker),
                        202);
        indexWorker.tick();
        String jobPath = path + "/index-jobs/" + job.get("jobId").asText();
        var current = send("GET", jobPath, null, 200);
        String revision = current.get("revisionId").asText();
        String source = path + "/sources/" + current.get("sourceId").asText();
        var person =
                db.queryForObject(
                        "select id from account where login_norm=?", UUID.class, "admin" + suffix);
        version = current.get("revisionVersion").asInt();
        var assignment =
                "/review-assignments/"
                        + post(
                                        path + "/revisions/" + revision + "/review-assignments",
                                        Map.of(
                                                "reviewerId",
                                                person,
                                                "expiresAt",
                                                java.time.OffsetDateTime.now()
                                                        .plusDays(1)
                                                        .toString()))
                                .asText();
        token = reviewer;
        epoch = reviewerEpoch;
        var read = send("GET", assignment + "/materials", null, 200);
        version = 1;
        post(
                assignment + "/decisions",
                Map.of(
                        "decision",
                        "APPROVE",
                        "reason",
                        "checked",
                        "manifestDigest",
                        read.get("manifestDigest").asText(),
                        "reportDigest",
                        read.get("reportDigest").asText()));
        token = manager;
        epoch = managerEpoch;
        current = send("GET", jobPath, null, 200);
        version = current.get("revisionVersion").asInt();
        var probe =
                new HashMap<String, Object>(
                        Map.of(
                                "revisionId",
                                revision,
                                "query",
                                "scopefixture",
                                "expectedOrdinal",
                                0));
        if (embed != null) probe.put("embeddingProfileId", embed);
        var build = post(path + "/retrieval-tests", probe).get("buildId").asText();
        version = current.get("sourceVersion").asInt();
        send(
                "POST",
                source + "/publish",
                Map.of("revisionId", revision, "reason", "verified", "buildId", build),
                202);
        return new Marker(source, revision, build, version + 1, fileId, assignment);
    }

    private String prescriptionLifecycle(Field f, String path, String medicine) throws Exception {
        token = f.vet();
        var c = send("GET", path, null, 200);
        version = c.get("rowVersion").asInt();
        var confirmation =
                post(
                                path + "/notes",
                                Map.of("kind", "CONFIRMATION", "body", "synthetic confirmation"))
                        .asText();
        var source = c.at("/sources/0");
        var input =
                new HashMap<String, Object>(
                        Map.of(
                                "incidentId",
                                source.get("id").asText(),
                                "confirmationId",
                                confirmation,
                                "locationVersion",
                                source.get("locationVersion").asLong(),
                                "workerMemberId",
                                f.workerId(),
                                "basis",
                                "synthetic",
                                "restrictions",
                                "review required",
                                "validUntil",
                                java.time.OffsetDateTime.now().plusHours(2).toString(),
                                "lines",
                                List.of(
                                        Map.of(
                                                "medicineRevisionId",
                                                medicine,
                                                "requirements",
                                                "training only"))));
        String base = f.path() + "/prescriptions/";
        version++;
        String first = base + post(path + "/prescriptions", input).asText();
        version = 1;
        send("POST", first + "/submit", Map.of("reviewerMemberId", f.vetId()), 403);
        post(first + "/submit", Map.of());
        version = 2;
        assertThat(send("GET", first, null, 200).get("blocked").asText())
                .isEqualTo("REVIEWER_REQUIRED");
        token = f.owner();
        send("GET", first, null, 404);
        db.update(
                "insert into account(login_norm,password_hash,admin) select ?,password_hash,false"
                        + " from account where login_norm=?",
                "peer" + suffix,
                "staff" + suffix);
        version = 1;
        var invite =
                post(
                        f.path() + "/invitations",
                        Map.of(
                                "targetIdentity",
                                "peer" + suffix,
                                "vetVerified",
                                true,
                                "bindings",
                                List.of(Map.of("role", "VET", "houseId", f.house()))));
        String peer = sign("peer");
        accept(invite);
        select(f.farm());
        token = f.vet();
        version = 2;
        var assign =
                Map.of(
                        "reviewerMemberId",
                        send("GET", first, null, 200).at("/candidates/0/memberId").asText());
        post(first + "/assign-reviewer", assign);
        version = 3;
        var decision = Map.of("reason", "independent review");
        send("POST", first + "/approve", decision, 403);
        token = f.owner();
        send("POST", first + "/approve", decision, 403);
        token = peer;
        post(first + "/return", decision);
        send("POST", first + "/approve", decision, 412);
        String transferred = null;
        for (int i = 0; i < 5; i++) {
            if (i == 3) {
                token = f.owner();
                version = 1;
                transferred =
                        post(
                                        f.path() + "/pens",
                                        Map.of(
                                                "name",
                                                "alternate",
                                                "code",
                                                "RX-P",
                                                "houseId",
                                                f.house()))
                                .asText();
                var other =
                        post(
                                        f.path() + "/pens",
                                        Map.of(
                                                "name",
                                                "unlinked",
                                                "code",
                                                "RX-U",
                                                "houseId",
                                                f.house()))
                                .asText();
                var stock = f.path() + "/stock-events";
                post(
                        stock,
                        Map.of(
                                "target",
                                Map.of("batchId", f.batch(), "penId", other, "version", 0),
                                "count",
                                3,
                                "reason",
                                "separate"));
                post(
                        stock,
                        Map.of(
                                "source",
                                Map.of("batchId", f.batch(), "penId", f.pen(), "version", 1),
                                "target",
                                Map.of("batchId", f.batch(), "penId", transferred, "version", 0),
                                "count",
                                4,
                                "reason",
                                "transfer"));
                token = f.vet();
                version = send("GET", path, null, 200).get("rowVersion").asInt();
                input.put("targetPenId", other);
                send("POST", path + "/prescriptions", input, 404);
                input.put("targetPenId", transferred);
            }
            token = f.vet();
            version = send("GET", path, null, 200).get("rowVersion").asInt();
            String next = base + post(path + "/prescriptions", input).asText();
            version = 1;
            post(next + "/submit", assign);
            token = f.worker();
            send("GET", next, null, 404);
            token = peer;
            version = 2;
            post(next + "/approve", decision);
            send("POST", next + "/approve", decision, 412);
            token = f.worker();
            version = 3;
            assertThat(send("GET", next, null, 200).get("lines").asText())
                    .contains("training only");
            if (i == 4) return next;
            if (i == 3) {
                var rx = send("GET", next, null, 200);
                assertThat(rx.get("targetPenId").asText()).isEqualTo(transferred);
                assertThat(rx.get("pen").asText()).isEqualTo("alternate");
                token = f.owner();
                String stock = f.path() + "/stock-events";
                post(
                        stock,
                        Map.of(
                                "source",
                                Map.of("batchId", f.batch(), "penId", f.pen(), "version", 2),
                                "count",
                                1,
                                "reason",
                                "source"));
                token = f.worker();
                assertThat(send("GET", next, null, 200).get("blocked").isNull()).isTrue();
                token = f.owner();
                post(
                        stock,
                        Map.of(
                                "source",
                                Map.of("batchId", f.batch(), "penId", transferred, "version", 1),
                                "count",
                                1,
                                "reason",
                                "target"));
                token = f.worker();
                var held = send("GET", next, null, 200);
                assertThat(held.get("blocked").asText()).isEqualTo("POSITION_CHANGED");
                assertThat(held.get("lines").isNull()).isTrue();
                send("POST", next + "/execute", decision, 409);
                token = f.vet();
                post(next + "/withdraw", decision);
                version = send("GET", path, null, 200).get("rowVersion").asInt();
                send("POST", path + "/prescriptions", input, 404);
                input.put("locationVersion", 2);
                continue;
            }
            if (i == 2) {
                token = f.vet();
                version = send("GET", path, null, 200).get("rowVersion").asInt();
                String updated =
                        post(path + "/notes", Map.of("kind", "CONFIRMATION", "body", "reassessed"))
                                .asText();
                assertThat(send("GET", next, null, 200).get("blocked").asText())
                        .isEqualTo("CONFIRMATION_CHANGED");
                token = f.worker();
                version = 3;
                send("POST", next + "/execute", decision, 409);
                token = f.vet();
                post(next + "/withdraw", decision);
                version = send("GET", path, null, 200).get("rowVersion").asInt();
                send("POST", path + "/prescriptions", input, 404);
                input.put("confirmationId", updated);
                continue;
            }
            if (i == 1) {
                db.update("update account set enabled=false where login_norm=?", "staff" + suffix);
                db.update("update account set enabled=true where login_norm=?", "staff" + suffix);
                token = f.vet();
                assertThat(send("GET", next, null, 200).get("status").asText()).isEqualTo("PAUSED");
                version = 4;
                post(next + "/withdraw", decision);
                continue;
            }
            var clockTime = java.time.OffsetDateTime.now();
            token = f.vet();
            String plan =
                    post(
                                    f.path() + "/prevention-plans",
                                    Map.of(
                                            "batchId",
                                            f.batch(),
                                            "title",
                                            "linked",
                                            "code",
                                            "LINK",
                                            "medicated",
                                            true,
                                            "reviewRequired",
                                            "check",
                                            "windowStart",
                                            clockTime.minusMinutes(1).toString(),
                                            "windowEnd",
                                            clockTime.plusHours(1).toString(),
                                            "targets",
                                            List.of(
                                                    Map.of(
                                                            "penId",
                                                            f.pen(),
                                                            "locationVersion",
                                                            1,
                                                            "count",
                                                            1,
                                                            "prescriptionId",
                                                            next.substring(base.length())))))
                            .asText();
            version = 1;
            post(f.path() + "/prevention-plans/" + plan + "/confirm", Map.of());
            token = f.owner();
            version = 2;
            String target =
                    f.path()
                            + "/prevention-targets/"
                            + send("GET", f.path() + "/prevention-targets", null, 200)
                                    .at("/0/id")
                                    .asText();
            post(target + "/assign", Map.of("memberId", f.workerId()));
            token = f.worker();
            version = 3;
            send(
                    "POST",
                    target + "/feedback",
                    Map.of("completed", 1, "occurredAt", java.time.OffsetDateTime.now().toString()),
                    409);
            send("POST", next + "/execute", decision, 422);
            var executionInput =
                    new HashMap<String, Object>(
                            Map.of(
                                    "reason",
                                    "synthetic execution",
                                    "targetChecked",
                                    true,
                                    "restrictionsChecked",
                                    true,
                                    "occurredAt",
                                    java.time.OffsetDateTime.now().toString()));
            var lotA = Map.of("medicineRevisionId", medicine, "lotNo", "QA-001");
            executionInput.put(
                    "lots",
                    List.of(Map.of("medicineRevisionId", UUID.randomUUID(), "lotNo", "QA-X")));
            send("POST", next + "/execute", executionInput, 422);
            executionInput.put(
                    "lots",
                    List.of(lotA, Map.of("medicineRevisionId", medicine, "lotNo", " QA-001 ")));
            send("POST", next + "/execute", executionInput, 422);
            executionInput.put(
                    "lots",
                    List.of(lotA, Map.of("medicineRevisionId", medicine, "lotNo", "QA-002")));
            send("POST", next + "/block", executionInput, 422);
            executionInput.put("consumptions", stockForExecution(f,next));
            key = UUID.randomUUID().toString();
            var executionId = post(next + "/execute", executionInput);
            var receiptPath = f.path() + "/command-receipts/" + key;
            assertThat(send("GET", receiptPath, null, 200).path("id").asText())
                    .isEqualTo(executionId.asText());
            assertThat(post(next + "/execute", executionInput)).isEqualTo(executionId);
            assertThat(send("GET", next, null, 200).path("events").asText())
                    .contains("QA-001", "QA-002");
            executionInput.put("lots", List.of(lotA));
            send("POST", next + "/execute", executionInput, 409);
            key = null;
            send("POST", next + "/execute", executionInput, 412);
            token = f.owner();
            send("GET", receiptPath, null, 404);
            token = f.worker();
            post(
                    target + "/feedback",
                    Map.of(
                            "completed",
                            1,
                            "occurredAt",
                            java.time.OffsetDateTime.now().toString()));
            version = 4;
            send("POST", next + "/release", decision, 403);
            token = f.vet();
            post(next + "/release", Map.of("reason", "restrictions verified"));
            assertThat(send("GET", next, null, 200).get("events").asText())
                    .contains("EXECUTE", "RELEASE");
        }
        throw new AssertionError();
    }

    private String liveProfile(String purpose) throws Exception {
        return liveProfile(purpose, null);
    }

    private String liveProfile(String purpose, String farm) throws Exception {
        String path = "/platform/model-profiles";
        var input =
                new HashMap<String, Object>(
                        Map.of(
                                "code",
                                purpose + suffix,
                                "title",
                                "local",
                                "purpose",
                                purpose,
                                "endpointRef",
                                "LOCAL",
                                "modelName",
                                "test",
                                "modelRevision",
                                "v1",
                                "maxInputChars",
                                8000,
                                "timeoutSeconds",
                                5,
                                "permittedScope",
                                "PUBLIC"));
        if (farm != null) {
            input.put("farmId", farm);
            input.put("permittedScope", "CLINICAL");
        }
        if (purpose.equals("EMBEDDING")) input.put("dimensions", 2);
        var id = post(path, input).asText();
        version = 1;
        post(path + "/" + id + "/probe", Map.of());
        version = 2;
        post(path + "/" + id + "/enable", Map.of());
        return id;
    }

    @Test
    @EnabledIfEnvironmentVariable(named = "PIGHEALTH_INGEST_TEST", matches = "true")
    void executedPrescriptionHandover() throws Exception {
        publication(true, RxScenario.EXECUTED);
    }

    @Test
    @EnabledIfEnvironmentVariable(named = "PIGHEALTH_INGEST_TEST", matches = "true")
    void activePrescriptionHandover() throws Exception {
        publication(true, RxScenario.ACTIVE);
    }

    enum RxScenario {
        CATALOG_WITHDRAWAL,
        ACTIVE,
        EXECUTED
    }

    // The existing clinical lifecycle now creates explicit synthetic stock receipts
    // and chooses actual quantities; never infer a debit from its packaging labels.
    private List<Map<String,Object>> stockForExecution(Field f,String rx) throws Exception {
        String prior=token;int priorEpoch=epoch,priorVersion=version;String priorKey=key;
        token=f.owner();epoch=2;key=null;
        try {
            String id=rx.substring(rx.lastIndexOf('/')+1);
            var medicines=db.queryForList("select medicine_revision_id from prescription_line where prescription_id=?::uuid",UUID.class,id);
            List<Map<String,Object>> allocations=new ArrayList<>();
            for(UUID medicine:medicines){
                String lot=post(f.path()+"/medicine-stock/lots",Map.of("medicineRevisionId",medicine,
                    "lotNo","QA-STOCK-"+UUID.randomUUID(),"unit","mL","quantity","5.000",
                    "expiresOn",java.time.LocalDate.now().plusDays(30).toString(),"reason","Synthetic test receipt")).asText();
                allocations.add(Map.of("medicineRevisionId",medicine,"stockLotId",lot,"quantity","1.000","unit","mL","lotVersion",1));
            }
            return allocations;
        } finally {token=prior;epoch=priorEpoch;version=priorVersion;key=priorKey;}
    }

    private void handoverPrescription(Field f, String rx, boolean executed) throws Exception {
        token = f.worker();
        epoch = 2;
        version = 3;
        if (executed)
            post(
                    rx + "/execute",
                    Map.of(
                            "targetChecked",
                            true,
                            "restrictionsChecked",
                            true,
                            "reason",
                            "recorded",
                            "occurredAt",
                            java.time.OffsetDateTime.now().toString(),
                            "consumptions",stockForExecution(f,rx)));
        db.update(
                "insert into account(login_norm,password_hash,admin) select ?,password_hash,false"
                        + " from account where login_norm=?",
                "replacement" + suffix,
                "staff" + suffix);
        token = f.owner();
        version = 1;
        var invite =
                post(
                        f.path() + "/invitations",
                        Map.of(
                                "targetIdentity",
                                "replacement" + suffix,
                                "vetVerified",
                                true,
                                "bindings",
                                List.of(Map.of("role", "VET", "houseId", f.house()))));
        var successor = sign("replacement");
        accept(invite);
        select(f.farm());
        send("GET", rx, null, 404);
        token = f.owner();
        post(f.path() + "/members/" + f.vetId() + "/suspend", Map.of("reason", "departure"));
        var work =
                db.queryForMap(
                        "select id,row_version from work_item where farm_id=?::uuid and"
                                + " kind='CASE'",
                        f.farm());
        var item = f.path() + "/work-items/" + work.get("id");
        version = ((Number) work.get("row_version")).intValue();
        var member =
                db.queryForObject(
                        "select member_id from duty_candidate where farm_id=?::uuid and"
                                + " login_norm=? and pen_id=?::uuid",
                        UUID.class,
                        f.farm(),
                        "replacement" + suffix,
                        f.pen());
        post(item + "/reassign", Map.of("reason", "handover", "memberId", member));
        send("GET", rx, null, 404);
        token = f.worker();
        version = 3;
        send("POST", rx + "/execute", Map.of("reason", "stale"), 412);
        assertThat(
                        db.queryForObject(
                                "select count(*) from work_item where farm_id=?::uuid and kind in"
                                        + " ('RX_EXECUTION','RX_REVIEW') and status='OPEN'",
                                Integer.class,
                                f.farm()))
                .isZero();
        token = successor;
        var record = send("GET", rx, null, 200);
        assertThat(record.path("responsible").asBoolean()).isTrue();
        assertThat(record.path("author").asBoolean()).isFalse();
        assertThat(record.path("reviewer").asBoolean()).isFalse();
        assertThat(record.path("status").asText()).isEqualTo(executed ? "EXECUTED" : "PAUSED");
        version = record.get("rowVersion").asInt();
        var evidence = Map.of("reason", "handover verification");
        send("POST", rx + "/submit", evidence, 403);
        send("POST", rx + (executed ? "/withdraw" : "/release"), evidence, 409);
        post(rx + (executed ? "/release" : "/withdraw"), evidence);
        token = f.worker();
        var result = send("GET", rx, null, 200);
        assertThat(result.path("status").asText()).isEqualTo(executed ? "RELEASED" : "WITHDRAWN");
        if (executed)
            assertThat(result.path("events").asText())
                    .contains("EXECUTE", "RELEASE", "replacement" + suffix);
    }

    void publication(boolean global) throws Exception {
        publication(global, RxScenario.CATALOG_WITHDRAWAL);
    }

    void publication(boolean global, RxScenario scenario) throws Exception {
        var f = fieldSetup();
        String editor = f.owner();
        if (global) {
            db.update(
                    "insert into account(login_norm,password_hash,admin) select"
                            + " ?,password_hash,true from account where login_norm=?",
                    "editor" + suffix,
                    "admin" + suffix);
            editor = sign("editor");
        }
        var path = global ? "/platform" : f.path();
        var library =
                post(
                                path + "/knowledge-bases",
                                Map.of(
                                        "code",
                                        "FIELD" + suffix,
                                        "title",
                                        "reference",
                                        "audience",
                                        global ? "ALL" : "VET"))
                        .asText();
        String chat = global ? liveProfile("CHAT") : null;
        String embed = global ? liveProfile("EMBEDDING") : null;
        String rank = global ? liveProfile("RERANK") : null;
        var route = path + "/knowledge-bases/" + library + "/revisions";
        String previous = null;
        String source = "";
        JsonNode first = null;
        String experiment = null;
        for (int step = 1; step <= 3; step++) {
            int n = step == 2 ? 2 : 1;
            JsonNode job = first;
            if (step < 3) {
                var file =
                        new org.springframework.mock.web.MockMultipartFile(
                                "file",
                                "test.txt",
                                "text/plain",
                                ("batch sample token" + n).getBytes());
                var req =
                        org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                                .multipart("/api/v1" + path + "/files")
                                .file(file)
                                .param("knowledge", "true")
                                .header("Authorization", "Bearer " + token)
                                .header("X-Context-Version", epoch)
                                .header("Idempotency-Key", UUID.randomUUID());
                var fileId =
                        json.readTree(
                                        mvc.perform(req)
                                                .andReturn()
                                                .getResponse()
                                                .getContentAsByteArray())
                                .get("id")
                                .asText();
                job =
                        send(
                                "POST",
                                route,
                                Map.of(
                                        "fileId",
                                        fileId,
                                        "sourceKey",
                                        "guide",
                                        "title",
                                        "reference"),
                                202);
                if (!global && step == 1) {
                    var original = path + "/index-jobs/" + job.get("jobId").asText();
                    db.update("update farm set status='FROZEN' where id=?::uuid", f.farm());
                    db.update("update farm set status='ACTIVE' where id=?::uuid", f.farm());
                    indexWorker.tick();
                    var stopped = send("GET", original, null, 200);
                    assertThat(stopped.path("errorCode").asText()).isEqualTo("FARM_FROZEN");
                    assertThat(stopped.path("retryable").asBoolean()).isTrue();
                    version = stopped.get("rowVersion").asInt();
                    job = send("POST", original + "/retry", Map.of(), 202);
                }
                indexWorker.tick();
                if (step == 1) first = job;
            }
            var current = send("GET", path + "/index-jobs/" + job.get("jobId").asText(), null, 200);
            String revision = current.get("revisionId").asText();
            source = path + "/sources/" + current.get("sourceId").asText();
            String rev = path + "/revisions/" + revision;
            String reviewer = send("GET", rev + "/reviewers", null, 200).get(0).get("id").asText();
            if (global)
                reviewer =
                        db.queryForObject(
                                "select id::text from account where login_norm=?",
                                String.class,
                                "admin" + suffix);
            var until = java.time.OffsetDateTime.now().plusDays(1).toString();
            version = current.get("revisionVersion").asInt();
            var self =
                    db.queryForObject(
                            "select id from account where login_norm=?",
                            UUID.class,
                            (global ? "editor" : "owner") + suffix);
            send(
                    "POST",
                    rev + "/review-assignments",
                    Map.of("reviewerId", self, "expiresAt", until),
                    403);
            var q =
                    post(
                                    rev + "/review-assignments",
                                    Map.of("reviewerId", reviewer, "expiresAt", until))
                            .asText();
            String assignment = "/review-assignments/" + q;
            token = f.worker();
            epoch = 2;
            send("GET", assignment + "/materials", null, 404);
            token = f.vet();
            if (!global)
                assertThat(send("GET", path + "/work-items", null, 200).toString())
                        .contains("DOCUMENT_REVIEW");
            var read = send("GET", assignment + "/materials", null, 200);
            version = 1;
            var decision =
                    new HashMap<String, Object>(
                            Map.of(
                                    "decision",
                                    "APPROVE",
                                    "reason",
                                    "checked",
                                    "reportDigest",
                                    "wrong",
                                    "manifestDigest",
                                    read.get("manifestDigest").asText()));
            send("POST", assignment + "/decisions", decision, 409);
            decision.put("reportDigest", read.get("reportDigest").asText());
            post(assignment + "/decisions", decision);
            send("GET", assignment + "/materials", null, 404);
            token = editor;
            epoch = global ? 1 : 2;
            current = send("GET", path + "/index-jobs/" + job.get("jobId").asText(), null, 200);
            version = current.get("revisionVersion").asInt();
            var tests = path + "/retrieval-tests";
            var failure =
                    post(
                            tests,
                            Map.of(
                                    "revisionId",
                                    revision,
                                    "query",
                                    "notPresent",
                                    "expectedOrdinal",
                                    0));
            assertThat(failure.get("passed").asBoolean()).isFalse();
            if (n == 2) assertThat(post(tests, Map.of("query", "token1")).size()).isOne();
            var probe =
                    new HashMap<String, Object>(
                            Map.of(
                                    "revisionId",
                                    revision,
                                    "query",
                                    "token" + n,
                                    "expectedOrdinal",
                                    0));
            if (global) probe.put("embeddingProfileId", embed);
            var passed = post(tests, probe);
            assertThat(passed.get("passed").asBoolean()).isTrue();
            var change =
                    new HashMap<String, Object>(
                            Map.of(
                                    "revisionId",
                                    revision,
                                    "reason",
                                    "approved",
                                    "buildId",
                                    passed.get("buildId").asText()));
            if (previous != null) change.put("expectedActiveBuildId", previous);
            version = current.get("sourceVersion").asInt();
            if (step == 3) send("POST", source + "/publish", change, 409);
            send("POST", source + (step == 3 ? "/rollback" : "/publish"), change, 202);
            send("POST", source + "/publish", change, 412);
            previous = passed.get("buildId").asText();
            assertThat(post(tests, Map.of("query", "token" + n)).size()).isOne();
            if (global && step == 1) {
                var url = path + "/retrieval-experiments";
                var chunk = send("GET", url + "/labels", null, 200).get(0).path("id").asText();
                for (String invalid : List.of(chunk, UUID.randomUUID().toString())) {
                    send(
                            "POST",
                            url,
                            Map.of(
                                    "synthetic",
                                    true,
                                    "profileId",
                                    embed,
                                    "labels",
                                    List.of(
                                            Map.of(
                                                    "query",
                                                    "token1",
                                                    "chunkId",
                                                    chunk,
                                                    "additionalChunkIds",
                                                    List.of(invalid)))),
                            400);
                }
                var comparison =
                        Map.of(
                                "synthetic",
                                true,
                                "profileId",
                                embed,
                                "rerankProfileId",
                                rank,
                                "labels",
                                List.of(Map.of("query", "token1", "chunkId", chunk)));
                var four = url + "/" + post(url, comparison).asText();
                var report = send("GET", four, null, 200).path("report");
                assertThat(report.at("/reranker/id").asText()).isEqualTo(rank);
                assertThat(report.at("/questions/0/RERANK/rank").asInt()).isOne();
                assertThat(report.at("/application/commit").asText())
                        .matches("unknown|[a-f0-9]{40,64}");
                send("POST", four + "/repeat", Map.of("synthetic", false), 400);
                var replay = url + "/" + post(four + "/repeat", Map.of("synthetic", true)).asText();
                var rerun = send("GET", replay, null, 200).path("report");
                assertThat(rerun.at("/baseline/id").asText())
                        .isEqualTo(four.substring(four.lastIndexOf('/') + 1));
                assertThat(rerun.at("/questions/0/baseline/RERANK/recallAt5").asDouble())
                        .isEqualTo(1d);
                assertThat(rerun.path("builds")).isEqualTo(report.path("builds"));
                assertThat(rerun.path("reranker")).isEqualTo(report.path("reranker"));
                assertThat(rerun.path("profile")).isEqualTo(report.path("profile"));
                if (scenario == RxScenario.CATALOG_WITHDRAWAL) {
                    var other = liveProfile("RERANK");
                    for (var invalid : List.of(rank, embed)) {
                        send(
                                "POST",
                                four + "/repeat",
                                Map.of("synthetic", true, "compareRerankProfileId", invalid),
                                invalid.equals(rank) ? 400 : 409);
                    }
                    var alternate = Map.of("synthetic", true, "compareRerankProfileId", other);
                    var comparisonId = post(four + "/repeat", alternate).asText();
                    var contrast = send("GET", url + "/" + comparisonId, null, 200).path("report");
                    assertThat(contrast.path("reranker").path("id").asText()).isEqualTo(other);
                    assertThat(contrast.at("/baseline/reranker"))
                            .isEqualTo(report.path("reranker"));
                    assertThat(contrast.path("builds")).isEqualTo(report.path("builds"));
                    assertThat(contrast.at("/questions/0/candidateGroups").size()).isPositive();
                    for (String key : List.of("candidateGroups", "query", "expectedIds"))
                        assertThat(contrast.at("/questions/0/" + key))
                                .isEqualTo(report.at("/questions/0/" + key));

                    for (boolean legacy : List.of(true, false)) {
                        var fixture =
                                db.queryForObject(
                                        """
                                        insert into retrieval_experiment(actor,profile_id,build_ids,report)
                                        select actor,profile_id,build_ids,case when ? then report #- '{questions,0,candidateGroups}' else jsonb_set(report,'{questions,0,candidateGroups}','[]') end
                                        from retrieval_experiment where id=?::uuid returning id
                                        """,
                                        UUID.class,
                                        legacy,
                                        comparisonId);
                        var error =
                                send(
                                        "POST",
                                        url + "/" + fixture + "/repeat",
                                        Map.of("synthetic", true, "compareRerankProfileId", rank),
                                        409);
                        assertThat(error.path("code").asText())
                                .isEqualTo(legacy ? "MISSING_CANDIDATES" : "CANDIDATES_CHANGED");
                    }
                }
                var rating =
                        Map.of(
                                "question",
                                0,
                                "method",
                                "RERANK",
                                "rank",
                                1,
                                "chunkId",
                                chunk,
                                "supported",
                                true);
                post(four + "/samples", rating);
                send("POST", four + "/samples", rating, 409);
                var run =
                        post(
                                        url,
                                        Map.of(
                                                "synthetic",
                                                true,
                                                "profileId",
                                                embed,
                                                "labels",
                                                List.of(
                                                        Map.of("query", "token1", "chunkId", chunk),
                                                        Map.of(
                                                                "query",
                                                                "absentword",
                                                                "chunkId",
                                                                chunk))))
                                .asText();
                var detail = url + "/" + run;
                experiment = detail;
                send("POST", detail + "/samples", rating, 400);
                var questions = send("GET", detail, null, 200).path("report").path("questions");
                assertThat(questions.size()).isEqualTo(2);
                for (var method : List.of("BM25", "VECTOR", "RRF"))
                    assertThat(questions.get(0).path(method).path("rank").asInt()).isOne();
                assertThat(questions.at("/0/BM25/recallAt5").asDouble()).isEqualTo(1d);
                assertThat(questions.at("/0/BM25/reciprocalRank").asDouble()).isEqualTo(1d);
                assertThat(questions.at("/1/BM25/reciprocalRank").asDouble(-1)).isZero();
                assertThat(questions.get(1).path("BM25").path("rank").asInt()).isZero();
                var sample =
                        Map.of(
                                "question",
                                0,
                                "method",
                                "RRF",
                                "rank",
                                1,
                                "chunkId",
                                chunk,
                                "supported",
                                true);
                post(detail + "/samples", sample);
                send("POST", detail + "/samples", sample, 409);
                assertThat(send("GET", detail, null, 200).path("samples").size()).isOne();
            }
            if (global && step == 2) {
                send("GET", experiment, null, 404);
                send("POST", experiment + "/repeat", Map.of("synthetic", true), 404);
            }
            String answerPath = null, citationPath = null;
            var search = f.path() + "/knowledge-search";
            int savedVersion = version;
            token = f.worker();
            epoch = 2;
            if (global && step == 1) send("GET", experiment, null, 403);
            var request =
                    new HashMap<String, Object>(Map.of("query", "token" + n, "publicOnly", global));
            if (global) {
                request.put("embeddingProfileId", embed);
                request.put("rerankProfileId", rank);
                var conversations = f.path() + "/conversations";
                var convo =
                        post(conversations, Map.of("title", "test guide", "publicOnly", true))
                                .asText();
                var asks = conversations + "/" + convo + "/answers";
                var run =
                        send(
                                "POST",
                                asks,
                                Map.of(
                                        "question",
                                        "token1",
                                        "chatProfileId",
                                        chat,
                                        "embeddingProfileId",
                                        embed,
                                        "rerankProfileId",
                                        rank),
                                202);
                answerPath = f.path() + "/answer-runs/" + run.get("runId").asText();
                citationPath =
                        f.path() + "/messages/" + run.get("messageId").asText() + "/citations/K1";
                answerWorker.tick();
                assertThat(send("GET", answerPath, null, 200).get("status").asText())
                        .isEqualTo("COMPLETED");
                assertThat(send("GET", citationPath, null, 200).get("body").asText())
                        .contains("token1");
                var stopped = send("POST", asks, Map.of("question", "token1"), 202);
                String rating = answerPath + "/feedback";
                send("POST", rating, Map.of("category", "FREE_TEXT"), 422);
                post(rating, Map.of("category", "CITATION"));
                send("POST", rating, Map.of("category", "HELPFUL"), 412);
                assertThat(send("GET", conversations + "/" + convo + "/messages", null, 200)
                                .at("/1/feedback").asText()).isEqualTo("CITATION");
                post(rating, Map.of("category", "CLEAR", "previous", "CITATION"));
                String stop = f.path() + "/answer-runs/" + stopped.get("runId").asText();
                post(stop + "/cancel", Map.of());
                post(stop + "/cancel", Map.of());
                assertThat(send("GET", stop, null, 200).get("status").asText())
                        .isEqualTo("CANCELLED");
                token = f.owner();
                send("GET", answerPath, null, 404);
                send("POST", rating, Map.of("category", "HELPFUL"), 404);
                send("GET", citationPath, null, 404);
                token = f.worker();
                var matches = post(search, request);
                assertThat(matches.get("warnings").size())
                        .as("retrieval warning code: %s", matches.at("/warnings/0").asText())
                        .isZero();
                assertThat(matches.at("/hits/0/body").asText()).contains("token1");
                token = editor;
                epoch = 1;
                version = 3;
                for (String model : List.of(embed, rank))
                    post("/platform/model-profiles/" + model + "/disable", Map.of());
                token = f.worker();
                epoch = 2;
                var fallback = post(search, request);
                assertThat(fallback.get("warnings").toString())
                        .contains("EMBEDDING_UNAVAILABLE", "RERANK_UNAVAILABLE");
                assertThat(fallback.at("/hits/0/body").asText()).contains("token1");
            } else {
                assertThat(post(search, request).get("hits").size()).isZero();
                token = f.vet();
                assertThat(post(search, request).at("/hits/0/body").asText()).contains("token" + n);
                assertThat(
                                post(search, Map.of("query", "token" + n, "publicOnly", true))
                                        .get("hits")
                                        .size())
                        .isZero();
            }
            token = editor;
            epoch = global ? 1 : 2;
            version = savedVersion;
            if (global) {
                var hit = send("GET", "/platform/catalog-evidence?query=token1", null, 200).get(0);
                var input = new HashMap<String, Object>();
                input.put("kind", "DISEASE");
                input.put("code", "DEMO" + suffix);
                input.put("title", "Example");
                input.put("category", "training");
                input.put("summary", "sample summary");
                input.put("cautions", "training only");
                input.put("reviewerId", reviewer);
                input.put("expiresAt", until);
                input.put(
                        "evidence",
                        List.of(
                                Map.of(
                                        "chunkId",
                                        hit.get("chunkId").asText(),
                                        "buildId",
                                        previous)));
                var id = post("/platform/catalog-entries", input).asText();
                String detail = f.path() + "/diseases/" + id,
                        release = "/platform/catalog-revisions/" + id + "/publish",
                        decide = "/catalog-reviews/" + id + "/decisions";
                version = 1;
                send("POST", release, Map.of("reason", "early"), 409);
                token = f.worker();
                epoch = 2;
                send("GET", detail, null, 404);
                var approval = Map.of("decision", "APPROVE", "reason", "checked");
                send("POST", decide, approval, 404);
                token = f.vet();
                assertThat(send("GET", "/catalog-reviews", null, 200).toString())
                        .contains("token1");
                post(decide, approval);
                token = editor;
                epoch = 1;
                version = 2;
                post(release, Map.of("reason", "approved"));
                token = f.worker();
                epoch = 2;
                assertThat(send("GET", detail, null, 200).toString())
                        .contains("sample summary", "token1");
                send("GET", f.path() + "/medicines/" + id, null, 404);
                token = editor;
                epoch = 1;
                input.put("kind", "MEDICINE");
                input.put("code", "MED" + suffix);
                var med = post("/platform/catalog-entries", input).asText();
                token = f.vet();
                epoch = 2;
                version = 1;
                post("/catalog-reviews/" + med + "/decisions", approval);
                token = editor;
                epoch = 1;
                version = 2;
                post(
                        "/platform/catalog-revisions/" + med + "/publish",
                        Map.of("reason", "approved"));
                String clinical = liveProfile("CHAT", f.farm());
                epoch = 2;
                var reported = claim(f);
                post(reported + "/open-case", Map.of("reason", "check"));
                var caseId = send("GET", f.path() + "/casebook", null, 200).at("/0/id").asText();
                var casePath = f.path() + "/cases/" + caseId;
                String thread =
                        post(f.path() + "/conversations", Map.of("title", "mix", "caseId", caseId))
                                .asText();
                var mix =
                        send(
                                "POST",
                                f.path() + "/conversations/" + thread + "/answers",
                                Map.of("question", "token1", "chatProfileId", clinical),
                                202);
                answerWorker.tick();
                version = 1;
                post(
                        casePath + "/adoptions",
                        Map.of(
                                "messageId",
                                mix.get("messageId").asText(),
                                "selectedEvidence",
                                List.of("D1", "K1"),
                                "editedText",
                                "reviewed evidence",
                                "confirmed",
                                true));
                String rx = prescriptionLifecycle(f, casePath, med);
                if (scenario != RxScenario.CATALOG_WITHDRAWAL) {
                    handoverPrescription(f, rx, scenario == RxScenario.EXECUTED);
                    return;
                }
                token = editor;
                epoch = 1;
                version = current.get("sourceVersion").asInt() + 1;
                change.put("expectedActiveBuildId", previous);
                send("POST", source + "/withdraw", change, 202);
                token = f.worker();
                epoch = 2;
                token = f.vet();
                assertThat(send("GET", casePath, null, 200).get("notes").toString())
                        .contains("\"needsReview\":true");
                token = f.worker();
                version = 3;
                var stopped = send("GET", rx, null, 200);
                assertThat(stopped.get("blocked").asText()).isEqualTo("MEDICINE_CHANGED");
                assertThat(stopped.get("lines").isNull()).isTrue();
                send(
                        "POST",
                        rx + "/execute",
                        Map.of(
                                "reason",
                                "after withdrawal",
                                "targetChecked",
                                true,
                                "restrictionsChecked",
                                true,
                                "occurredAt",
                                java.time.OffsetDateTime.now().toString()),
                        409);
                db.queryForObject("select pause_invalid_rx()", Integer.class);
                db.queryForObject("select pause_invalid_rx()", Integer.class);
                assertThat(send("GET", rx, null, 200).get("status").asText()).isEqualTo("PAUSED");
                assertThat(
                                db.queryForObject(
                                        "select count(*) from audit_event where subject=? and"
                                                + " action='RX_PAUSED'",
                                        Integer.class,
                                        java.util.UUID.fromString(stopped.get("id").asText())))
                        .isOne();
                assertThat(
                                db.queryForObject(
                                        "select count(*) from notification where recipient=(select"
                                            + " id from account where login_norm=?) and event like"
                                            + " 'ADOPTION_RECHECK_%'",
                                        Integer.class, "admin" + suffix))
                        .isOne();
                token = f.worker();
                send("GET", citationPath, null, 404);
                var hidden = send("GET", answerPath, null, 200);
                send("POST", answerPath + "/feedback", Map.of("category", "HELPFUL"), 404);
                assertThat(hidden.get("hidden").asBoolean()).isTrue();
                assertThat(hidden.get("body").isNull()).isTrue();
                var stale = send("GET", detail, null, 200);
                assertThat(stale.get("valid").asBoolean()).isFalse();
                assertThat(stale.toString()).doesNotContain("token1", "sample summary");
                handoverPrescription(f, rx, false);
                return;
            }
            if (step == 3) {
                assertThat(post(tests, Map.of("query", "token2")).size()).isZero();
                version++;
                change.put("expectedActiveBuildId", previous);
                send("POST", source + "/withdraw", change, 202);
                assertThat(post(tests, Map.of("query", "token1")).size()).isZero();
            }
        }
    }

    @Test
    void vetCanReportOnlyInServiceArea() throws Exception {
        var f = fieldSetup();
        String path = f.path();
        String house = post(path + "/houses", Map.of("code", "H2", "name", "outside")).asText();
        String pen =
                post(path + "/pens", Map.of("code", "P2", "name", "outside", "houseId", house))
                        .asText();
        post(
                path + "/stock-events",
                Map.of(
                        "target",
                        Map.of("batchId", f.batch(), "penId", pen, "version", 0),
                        "count",
                        3,
                        "reason",
                        "in"));
        var outside = f.report();
        outside.put("houseId", house);
        outside.put("penId", pen);
        token = f.vet();
        var own = send("POST", path + "/incidents", f.report(), 201);
        assertThat(own.path("mine").asBoolean()).isTrue();
        assertThat(
                        send(
                                        "GET",
                                        path + "/submissions/" + outside.get("clientEventId"),
                                        null,
                                        404)
                                .path("code")
                                .asText())
                .isEqualTo("NOT_FOUND");
        for (String user : List.of(f.vet(), f.worker())) {
            token = user;
            assertThat(send("GET", path + "/directory", null, 200).toString())
                    .doesNotContain(house, pen);
            send("POST", path + "/incidents", outside, 404);
            send("GET", path + "/submissions/" + outside.get("clientEventId"), null, 404);
        }
        token = f.owner();
        assertThat(send("GET", path + "/incidents", null, 200).size()).isOne();
    }

    @Test
    void normalRecordAndStockRecheck() throws Exception {
        var f = fieldSetup();
        String path = f.path();
        var plan =
                Map.of(
                        "name",
                        "once",
                        "cadenceDays",
                        0,
                        "deadlineMinutes",
                        30,
                        "memberId",
                        f.workerId(),
                        "penId",
                        f.pen(),
                        "batchId",
                        f.batch(),
                        "checklist",
                        List.of("check"));
        post(path + "/inspection-plans", plan);
        var task = send("GET", path + "/inspection-tasks", null, 200).at("/0/id").asText();
        token = f.worker();
        post(path + "/inspection-tasks/" + task + "/start", Map.of());
        version = 2;
        var normal =
                post(
                        path + "/inspection-tasks/" + task + "/submit",
                        Map.of(
                                "observedCount",
                                20,
                                "observedAt",
                                java.time.OffsetDateTime.now().toString(),
                                "outcome",
                                "NORMAL",
                                "answers",
                                List.of("NORMAL")));
        assertThat(normal.get("incidentIds").size()).isZero();
        token = f.owner();
        version = 1;
        post(path + "/inspection-plans", plan);
        post(
                path + "/stock-events",
                Map.of(
                        "source",
                        Map.of("batchId", f.batch(), "penId", f.pen(), "version", 1),
                        "count",
                        3,
                        "reason",
                        "test"));
        var moved = send("GET", path + "/inspection-tasks", null, 200).get(0);
        assertThat(moved.get("status").asText()).isEqualTo("MOVED");
        version = 2;
        post(
                path + "/inspection-tasks/" + moved.get("id").asText() + "/reassign",
                Map.of("memberId", f.workerId(), "reason", "checked"));
        token = f.worker();
        assertThat(send("GET", path + "/inspection-tasks", null, 200).at("/0/stock").asInt())
                .isEqualTo(17);
    }

    String claim(Field f) throws Exception {
        version = 1;
        token = f.worker();
        String path =
                f.path()
                        + "/incidents/"
                        + send("POST", f.path() + "/incidents", f.report(), 201).get("id").asText();
        send("POST", path + "/claim", Map.of(), 404);
        token = f.owner();
        var assign = Map.of("memberId", f.vetId(), "reason", "dispatch");
        post(path + "/assign", assign);
        version = 2;
        token = f.vet();
        key = UUID.randomUUID().toString();
        post(path + "/claim", Map.of());
        post(path + "/claim", Map.of());
        key = null;
        send("POST", path + "/claim", Map.of(), 412);
        version = 3;
        token = f.owner();
        send("POST", path + "/assign", assign, 409);
        token = f.vet();
        return path;
    }

    @Autowired com.linyi.pighealth.clinical.service.PreventionService prevention;

    @Test
    void preventionLifecycle() throws Exception {
        var f = fieldSetup();
        var plans = f.path() + "/prevention-plans";
        var tasks = f.path() + "/prevention-targets";
        var now = java.time.OffsetDateTime.now();
        var target = Map.of("penId", f.pen(), "locationVersion", 1, "count", 12);
        var input = new HashMap<String, Object>();
        input.put("title", "training");
        input.put("batchId", f.batch());
        input.put("code", "P01");
        input.put("windowStart", now.minusHours(1).toString());
        input.put("windowEnd", now.plusHours(4).toString());
        input.put("reviewRequired", "verify totals");
        input.put("targets", List.of(target));
        token = f.owner();
        send("POST", plans, input, 403);
        token = f.vet();
        input.put("medicated", true);
        send("POST", plans, input, 422);
        input.put("medicated", false);
        var plan = plans + "/" + post(plans, input).asText();
        send("POST", plans, input, 409);
        token = f.owner();
        version = 1;
        assertThat(send("GET", tasks, null, 200).size()).isZero();
        send("POST", plan + "/confirm", Map.of(), 404);
        token = f.vet();
        post(plan + "/confirm", Map.of());
        var task = tasks + "/" + send("GET", tasks, null, 200).at("/0/id").asText();
        var assign = Map.of("memberId", f.workerId());
        version = 2;
        send("POST", task + "/assign", assign, 403);
        token = f.owner();
        post(task + "/assign", assign);
        token = f.worker();
        version = 3;
        send(
                "POST",
                task + "/feedback",
                Map.of("completed", 12, "occurredAt", now.toString()),
                422);
        now = java.time.OffsetDateTime.now();
        var partial = Map.of("completed", 5, "occurredAt", now.toString(), "reason", "deferred");
        send("POST", task + "/feedback", Map.of("completed", 5, "occurredAt", now.toString()), 422);
        post(task + "/feedback", partial);
        send("POST", task + "/feedback", partial, 412);
        token = f.owner();
        version = 1;
        var other =
                post(
                                f.path() + "/pens",
                                Map.of("code", "P3", "name", "independent", "houseId", f.house()))
                        .asText();
        post(
                f.path() + "/stock-events",
                Map.of(
                        "target",
                        Map.of("batchId", f.batch(), "penId", other, "version", 0),
                        "count",
                        10,
                        "reason",
                        "arrival"));
        assertThat(send("GET", task, null, 200).has("eligiblePenIds")).isFalse();
        token = f.vet();
        version = 4;
        var adjust =
                Map.of(
                        "penId",
                        f.pen(),
                        "locationVersion",
                        1,
                        "windowStart",
                        now.minusMinutes(30).toString(),
                        "windowEnd",
                        now.plusHours(5).toString(),
                        "reason",
                        "recheck");
        var wrong = new HashMap<String, Object>(adjust);
        wrong.put("penId", other);
        assertThat(send("GET", task, null, 200).get("eligiblePenIds").size()).isEqualTo(1);
        send("POST", task + "/reschedule", wrong, 409);
        post(task + "/reschedule", adjust);
        token = f.owner();
        version = 5;
        post(task + "/assign", assign);
        version = 1;
        String second =
                post(
                                f.path() + "/pens",
                                Map.of("code", "P2", "name", "other", "houseId", f.house()))
                        .asText();
        post(
                f.path() + "/stock-events",
                Map.of(
                        "source",
                        Map.of("batchId", f.batch(), "penId", f.pen(), "version", 1),
                        "target",
                        Map.of("batchId", f.batch(), "penId", second, "version", 0),
                        "count",
                        7,
                        "reason",
                        "transfer"));
        token = f.worker();
        version = 6;
        send("POST", task + "/feedback", partial, 409);
        prevention.tick();
        prevention.tick();
        token = f.vet();
        version = 7;
        assertThat(send("GET", task, null, 200).get("reason").asText()).isEqualTo("MOVED");
        send("POST", task + "/reschedule", adjust, 409);
        var moved = new HashMap<String, Object>(adjust);
        moved.put("penId", second);
        post(task + "/reschedule", moved);
        token = f.owner();
        version = 8;
        post(task + "/assign", assign);
        token = f.worker();
        version = 9;
        now = java.time.OffsetDateTime.now();
        send("POST", task + "/feedback", Map.of("completed", 8, "occurredAt", now.toString()), 422);
        post(task + "/feedback", Map.of("completed", 7, "occurredAt", now.toString()));
        token = f.vet();
        version = 10;
        post(task + "/review", Map.of("reason", "verified"));
        var result = send("GET", task, null, 200);
        assertThat(result.get("status").asText()).isEqualTo("CLOSED");
        assertThat(result.get("completed").asInt()).isEqualTo(12);
        assertThat(result.at("/history/2/remaining").asInt()).isEqualTo(7);
        assertThat(result.at("/history/0/completed").asInt()).isEqualTo(5);
        input.put("code", "P02");
        input.put("targets", List.of(Map.of("penId", f.pen(), "locationVersion", 2, "count", 4)));
        var overdue = post(plans, input).asText();
        version = 1;
        post(plans + "/" + overdue + "/confirm", Map.of());
        db.update(
                "update prevention_target set window_end=now()-interval '1 minute' where plan_id=?",
                UUID.fromString(overdue));
        prevention.tick();
        prevention.tick();
        var hold = send("GET", tasks, null, 200).get(0);
        assertThat(hold.get("reason").asText()).isEqualTo("MISSED");
        version = 3;
        post(tasks + "/" + hold.get("id").asText() + "/cancel", Map.of("reason", "missed window"));
    }

    @Test
    void preventionIndependentTargets() throws Exception {
        twoTargetPlan(false);
    }

    @Test
    void preventionHandover() throws Exception {
        twoTargetPlan(true);
    }

    private void twoTargetPlan(boolean handover) throws Exception {
        var f = fieldSetup();
        var plans = f.path() + "/prevention-plans";
        var tasks = f.path() + "/prevention-targets";
        token = f.owner();
        version = 1;
        String second =
                post(
                                f.path() + "/pens",
                                Map.of("code", "P2", "name", "other", "houseId", f.house()))
                        .asText();
        post(
                f.path() + "/stock-events",
                Map.of(
                        "source",
                        Map.of("batchId", f.batch(), "penId", f.pen(), "version", 1),
                        "target",
                        Map.of("batchId", f.batch(), "penId", second, "version", 0),
                        "count",
                        7,
                        "reason",
                        "transfer"));
        token = f.vet();
        var a = Map.of("penId", f.pen(), "locationVersion", 2, "count", 8);
        var b = Map.of("penId", second, "locationVersion", 1, "count", 7);
        var now = java.time.OffsetDateTime.now();
        var data = new HashMap<String, Object>();
        data.put("code", "A");
        data.put("title", "check");
        data.put("batchId", f.batch());
        data.put("reviewRequired", "counts");
        data.put("windowStart", now.minusHours(1).toString());
        data.put("windowEnd", now.plusHours(1).toString());
        data.put("targets", List.of(a, a));
        send("POST", plans, data, 422);
        data.put("targets", List.of(a, b));
        String id = post(plans, data).asText();
        data.put("code", "B");
        send("POST", plans, data, 409);
        post(plans + "/" + id + "/confirm", Map.of());
        token = f.owner();
        version = 2;
        var rows = send("GET", tasks, null, 200);
        assertThat(rows.size()).isEqualTo(2);
        var first = tasks + "/" + rows.at("/0/id").asText();
        var other = tasks + "/" + rows.at("/1/id").asText();
        for (var uri : List.of(first, other))
            post(uri + "/assign", Map.of("memberId", f.workerId()));
        if (handover) {
            token = f.worker();
            version = 3;
            var current = send("GET", first, null, 200);
            assertThat(current.has("handovers")).isFalse();
            int count = current.path("targetCount").asInt();
            post(
                    first + "/feedback",
                    Map.of(
                            "completed",
                            count,
                            "occurredAt",
                            java.time.OffsetDateTime.now().toString()));
            db.update(
                    "insert into account(login_norm,password_hash,admin) select"
                            + " ?,password_hash,false from account where login_norm=?",
                    "relief" + suffix,
                    "staff" + suffix);
            token = f.owner();
            version = 1;
            var invite =
                    post(
                            f.path() + "/invitations",
                            Map.of(
                                    "targetIdentity",
                                    "relief" + suffix,
                                    "vetVerified",
                                    true,
                                    "bindings",
                                    List.of(Map.of("role", "VET", "houseId", f.house()))));
            var relief = sign("relief");
            accept(invite);
            select(f.farm());
            token = f.owner();
            post(f.path() + "/members/" + f.vetId() + "/suspend", Map.of("reason", "off duty"));
            prevention.tick();
            prevention.tick();
            var detail = send("GET", other, null, 200);
            assertThat(detail.path("status").asText()).isEqualTo("HOLD");
            assertThat(detail.path("reason").asText()).isEqualTo("VET_INACTIVE");
            var member = detail.at("/successors/0/memberId").asText();
            version = 2;
            send(
                    "PUT",
                    f.path() + "/members/" + f.vetId() + "/grants",
                    Map.of(
                            "vetVerified",
                            true,
                            "bindings",
                            List.of(Map.of("role", "VET", "houseId", f.house()))),
                    200);
            prevention.tick();
            token = f.vet();
            assertThat(send("GET", other, null, 200).path("status").asText()).isEqualTo("HOLD");
            assertThat(
                            db.queryForObject(
                                    "select count(*) from work_item where farm_id=?::uuid and"
                                        + " kind='PREVENTION' and assignee=(select account_id from"
                                        + " membership where id=?::uuid) and role='VET'",
                                    Integer.class,
                                    f.farm(),
                                    f.vetId()))
                    .isEqualTo(2);
            token = f.owner();
            version = 3;
            post(f.path() + "/members/" + f.vetId() + "/suspend", Map.of("reason", "departure"));
            prevention.tick();
            var versions = new HashMap<String, Integer>();
            for (var t : send("GET", tasks, null, 200))
                versions.put(t.path("id").asText(), t.path("rowVersion").asInt());
            var cmd = Map.of("memberId", member, "reason", "responsibility", "versions", versions);
            var url = plans + "/" + id + "/handover";
            version = detail.get("planVersion").asInt();
            token = relief;
            send("POST", url, cmd, 403);
            token = f.owner();
            send(
                    "POST",
                    url,
                    Map.of("memberId", member, "reason", "stale", "versions", Map.of()),
                    412);
            send(
                    "POST",
                    url,
                    Map.of("memberId", f.workerId(), "reason", "worker", "versions", versions),
                    409);
            key = UUID.randomUUID().toString();
            post(url, cmd);
            post(url, cmd);
            key = null;
            send("POST", url, cmd, 412);
            var audit =
                    send(
                            "GET",
                            f.path() + "/audit-events?action=handover&outcome=SUCCESS",
                            null,
                            200);
            assertThat(audit.at("/items/0/changes").asText())
                    .contains(
                            "prevention_handover",
                            "previous_vet",
                            "next_vet",
                            "owner_vet_id",
                            "plan_version")
                    .doesNotContain("review_required", "review_note", "counts");
            var transfers = send("GET", first, null, 200).path("handovers");
            assertThat(transfers.size()).isOne();
            assertThat(transfers.at("/0/reason").asText()).isEqualTo("responsibility");
            assertThat(transfers.at("/0/manager").asText()).isNotBlank();
            assertThat(send("GET", tasks, null, 200).at("/0").has("handovers")).isFalse();
            token = f.worker();
            send("GET", other, null, 404);
            token = relief;
            var check = send("GET", first, null, 200);
            assertThat(check.at("/handovers/0/nextVet").asText()).isNotBlank();
            assertThat(check.at("/handovers/0/previousVet").asText()).isNotBlank();
            assertThat(check.at("/handovers/0/reason").asText("")).isEmpty();
            assertThat(check.at("/handovers/0/manager").asText("")).isEmpty();
            assertThat(check.path("completed").asInt()).isEqualTo(count);
            assertThat(check.path("status").asText()).isEqualTo("REVIEW");
            version = check.get("rowVersion").asInt();
            post(first + "/review", Map.of("reason", "reviewed"));
            var hold = send("GET", other, null, 200);
            assertThat(hold.path("status").asText()).isEqualTo("HOLD");
            version = hold.get("rowVersion").asInt();
            post(other + "/cancel", Map.of("reason", "stop"));
            assertThat(
                            db.queryForObject(
                                    "select count(*) from prevention_handover where"
                                            + " plan_id=?::uuid",
                                    Integer.class,
                                    id))
                    .isOne();
            return;
        }
        token = f.worker();
        version = 3;
        post(
                first + "/feedback",
                Map.of(
                        "completed",
                        0,
                        "occurredAt",
                        java.time.OffsetDateTime.now().toString(),
                        "reason",
                        "not available"));
        db.update("update account set enabled=false where login_norm=?", "staff" + suffix);
        db.update("update account set enabled=true where login_norm=?", "staff" + suffix);
        send(
                "POST",
                other + "/feedback",
                Map.of(
                        "completed",
                        1,
                        "occurredAt",
                        java.time.OffsetDateTime.now().toString(),
                        "reason",
                        "retry"),
                412);
        token = f.vet();
        var check = send("GET", other, null, 200);
        assertThat(check.get("reason").asText()).isEqualTo("REASSIGN");
        assertThat(check.get("status").asText()).isEqualTo("HOLD");
        assertThat(send("GET", first, null, 200).at("/history/0/completed").asInt(-1)).isZero();
        version = 4;
        post(first + "/cancel", Map.of("reason", "verified not done"));
        assertThat(
                        db.queryForObject(
                                "select status from prevention_plan where id=?",
                                String.class,
                                UUID.fromString(id)))
                .isEqualTo("CONFIRMED");
        post(other + "/cancel", Map.of("reason", "access revoked"));
        assertThat(
                        db.queryForObject(
                                "select status from prevention_plan where id=?",
                                String.class,
                                UUID.fromString(id)))
                .isEqualTo("CLOSED");
    }

    @Test
    void lateReportUsesObservedMovement() throws Exception {
        var f = fieldSetup();
        var path = f.path();
        var stock = path + "/stock-events";
        var event = send("GET", stock, null, 200).at("/0/id").asText();
        var body = f.report();
        body.put("countUnknown", false);
        body.put("affectedCount", 17);
        post(
                stock,
                Map.of(
                        "source",
                        Map.of("batchId", f.batch(), "penId", f.pen(), "version", 1),
                        "count",
                        12,
                        "reason",
                        "out"));
        token = f.worker();
        var report = send("POST", path + "/incidents", body, 201);
        assertThat(report.path("stock").asInt()).isEqualTo(20);
        assertThat(report.hasNonNull("stockEventId")).isFalse();
        body.put("clientEventId", UUID.randomUUID());
        body.put("occurredAt", java.time.OffsetDateTime.now().toString());
        assertThat(send("POST", path + "/incidents", body, 422).path("code").asText())
                .isEqualTo("COUNT_EXPLANATION");
        token = f.owner();
        var incident = send("GET", path + "/incidents/" + report.path("id").asText(), null, 200);
        assertThat(incident.path("stockEventId").asText()).isEqualTo(event);
        assertThat(incident.path("stock").asInt()).isEqualTo(20);
        assertThat(incident.hasNonNull("description")).isFalse();
    }

    @Test
    void revisionCannotSkipDueInspection() throws Exception {
        var f = fieldSetup();
        var plans = f.path() + "/inspection-plans";
        var input =
                Map.of(
                        "name",
                        "daily",
                        "cadenceDays",
                        1,
                        "deadlineMinutes",
                        30,
                        "memberId",
                        f.workerId(),
                        "batchId",
                        f.batch(),
                        "penId",
                        f.pen(),
                        "checklist",
                        List.of("check"),
                        "firstAt",
                        java.time.OffsetDateTime.now().plusHours(1));
        var id = post(plans, input).asText();
        var path = plans + "/" + id + "/revisions";
        db.update(
                "update inspection_plan set next_at=now()-interval '1 minute' where id=?::uuid",
                id);
        var body = Map.of("plan", input, "reason", "reschedule");
        assertThat(send("POST", path, body, 409).path("code").asText())
                .isEqualTo("PLAN_DISPATCH_PENDING");
        assertThat(send("GET", plans, null, 200).at("/0/status").asText()).isEqualTo("ACTIVE");
        dispatch.tick();
        post(path, body);
        var tasks = send("GET", f.path() + "/inspection-tasks", null, 200);
        assertThat(tasks.size()).isOne();
        assertThat(tasks.at("/0/planRevision").asInt()).isOne();
    }

    @Test
    void inspectionRevisionPreservesIssuedTasks() throws Exception {
        var f = fieldSetup();
        var plans = f.path() + "/inspection-plans";
        var tasks = f.path() + "/inspection-tasks";
        var now = java.time.OffsetDateTime.now();
        var plan =
                new HashMap<String, Object>(
                        Map.of(
                                "name",
                                "daily",
                                "cadenceDays",
                                1,
                                "deadlineMinutes",
                                30,
                                "memberId",
                                f.workerId(),
                                "batchId",
                                f.batch(),
                                "penId",
                                f.pen(),
                                "checklist",
                                List.of("check"),
                                "firstAt",
                                now.minusMinutes(6)));
        var first = post(plans, plan).asText();
        var path = plans + "/" + first + "/revisions";
        var task = send("GET", tasks, null, 200).get(0);
        var revision = Map.of("plan", plan, "reason", "new checklist");
        token = f.worker();
        send("POST", path, revision, 403);
        post(tasks + "/" + task.path("id").asText() + "/start", Map.of());
        token = f.owner();
        assertThat(send("POST", path, revision, 409).path("code").asText())
                .isEqualTo("PLAN_SLOT_ISSUED");
        plan.put("firstAt", now.minusMinutes(2));
        plan.put("deadlineMinutes", 60);
        plan.put("checklist", List.of("new", "extra"));
        plan.put("penId", UUID.randomUUID());
        send("POST", path, revision, 422);
        plan.put("penId", f.pen());
        key = UUID.randomUUID().toString();
        var next = post(path, revision);
        assertThat(post(path, revision)).isEqualTo(next);
        key = null;
        send("POST", path, revision, 412);
        dispatch.tick();
        var list = send("GET", tasks, null, 200);
        assertThat(list.size()).isEqualTo(2);
        for (var t : list) {
            if (t.path("id").equals(task.path("id"))) {
                assertThat(t.path("planRevision").asInt()).isOne();
                assertThat(t.path("checklist")).isEqualTo(task.path("checklist"));
                assertThat(t.path("dueAt")).isEqualTo(task.path("dueAt"));
            } else {
                assertThat(t.path("planRevision").asInt()).isEqualTo(2);
                assertThat(t.path("checklist").asText()).contains("extra");
            }
        }
        token = f.worker();
        version = 2;
        post(
                tasks + "/" + task.path("id").asText() + "/submit",
                Map.of(
                        "clientEventId",
                        UUID.randomUUID(),
                        "observedAt",
                        now,
                        "observedCount",
                        20,
                        "answers",
                        List.of("NORMAL"),
                        "outcome",
                        "NORMAL"));
        token = f.owner();
        version = 1;
        post(plans + "/" + next.asText() + "/pause", Map.of("reason", "break"));
        version = 2;
        plan.remove("firstAt");
        var third = post(plans + "/" + next.asText() + "/revisions", revision);
        var history = send("GET", plans, null, 200);
        assertThat(history.size()).isEqualTo(3);
        for (var p : history) {
            assertThat(p.path("seriesId").asText()).isEqualTo(first);
            if (p.path("id").equals(third)) {
                assertThat(p.path("planRevision").asInt()).isEqualTo(3);
                assertThat(p.path("status").asText()).isEqualTo("PAUSED");
            } else assertThat(p.path("status").asText()).isEqualTo("FINISHED");
        }
        assertThat(send("GET", tasks, null, 200).size()).isEqualTo(2);
        assertThat(send("GET", f.path() + "/audit-events?action=revisions", null, 200).toString())
                .contains("previous_id", "series_id");
    }

    @Test
    void batchLocationHistory() throws Exception {
        var f = fieldSetup();
        var base = f.path();
        String url = base + "/batches/" + f.batch() + "/locations", stock = base + "/stock-events";
        token = f.worker();
        send("GET", url, null, 403);
        token = f.owner();
        send("GET", base + "/batches/" + UUID.randomUUID() + "/locations", null, 404);
        send("GET", url + "?cursor=" + UUID.randomUUID(), null, 400);
        send("GET", url + "?limit=101", null, 400);
        var pen =
                post(base + "/pens", Map.of("code", "P2", "houseId", f.house(), "name", "second"))
                        .asText();
        var move =
                post(
                                stock,
                                Map.of(
                                        "source",
                                        Map.of(
                                                "batchId", f.batch(), "penId", f.pen(), "version",
                                                1),
                                        "target",
                                        Map.of("batchId", f.batch(), "penId", pen, "version", 0),
                                        "count",
                                        6,
                                        "reason",
                                        "move"))
                        .asText();
        var page = send("GET", url + "?limit=1", null, 200);
        assertThat(page.path("items").size()).isEqualTo(2);
        assertThat(page.at("/items/0/count").asInt()).isEqualTo(14);
        assertThat(page.at("/items/1/count").asInt()).isEqualTo(6);
        assertThat(page.path("nextCursor").asText()).isEqualTo(move);
        var older = send("GET", url + "?cursor=" + move, null, 200);
        var at = page.at("/items/0/fromAt").asText();
        assertThat(older.at("/items/0/toAt").asText()).isEqualTo(at);
        assertThat(older.at("/items/0/nextEventId").asText()).isEqualTo(move);
        assertThat(older.path("items").size()).isOne();
        post(stock + "/" + move + "/corrections", Map.of("count", 0, "reason", "undo"));
        var past = send("GET", url + "?at=" + at, null, 200);
        assertThat(past.path("items").size()).isEqualTo(2);
        assertThat(past.at("/items/0/count").asInt()).isEqualTo(14);
        var now = send("GET", url + "?at=" + java.time.Instant.now(), null, 200);
        assertThat(now.path("items").size()).isOne();
        assertThat(now.at("/items/0/count").asInt()).isEqualTo(20);
        assertThat(now.at("/items/0/correctsId").asText()).isEqualTo(move);
        var next = post(base + "/batches", Map.of("code", "B2")).asText();
        post(
                stock,
                Map.of(
                        "source",
                        Map.of("batchId", f.batch(), "penId", f.pen(), "version", 3),
                        "target",
                        Map.of("batchId", next, "penId", pen, "version", 0),
                        "count",
                        20,
                        "reason",
                        "split"));
        post(base + "/batches/" + f.batch() + "/archive", Map.of("reason", "out"));
        var history = send("GET", url, null, 200);
        assertThat(history.at("/items/0/peerBatch").asText()).isEqualTo("B2");
        assertThat(history.at("/items/0/count").asInt()).isZero();
        assertThat(
                        send("GET", url + "?at=" + java.time.Instant.now(), null, 200)
                                .path("items")
                                .size())
                .isZero();
        assertThat(send("GET", url + "?at=" + at, null, 200)).isEqualTo(past);
    }

    @Test
    void frozenSuccessionKeepsInboxOnly() throws Exception {
        var f = fieldSetup();
        var base = f.path();
        var stock = base + "/stock-events";
        var event = send("GET", stock, null, 200).at("/0/id").asText();
        token = f.worker();
        post("/me/reminders", Map.of());
        send("POST", base + "/incidents", f.report(), 201);
        token = f.owner();
        var review =
                post(stock + "/" + event + "/reviews", Map.of("count", 17, "reason", "late"))
                        .asText();
        var admin = sign("admin");
        var owner =
                db.queryForMap(
                        "select id,row_version from account where login_norm=?", "owner" + suffix);
        version = ((Number) owner.get("row_version")).intValue();
        post("/platform/accounts/" + owner.get("id") + "/disable", Map.of("reason", "retired"));
        version = 1;
        var id =
                post(
                                "/platform" + base + "/handovers",
                                Map.of("targetIdentity", "staff" + suffix, "reason", "emergency"))
                        .asText();
        token = f.worker();
        epoch = 2;
        post("/me/handovers/" + id + "/accept", Map.of());
        token = admin;
        epoch = 1;
        version = 2;
        post("/platform/handovers/" + id + "/confirm", Map.of());
        token = f.worker();
        epoch = 2;
        send("GET", base + "/stock-reviews", null, 404);
        token = admin;
        epoch = 1;
        version = 3;
        post("/platform" + base + "/restore", Map.of("reason", "resume"));
        token = f.worker();
        epoch = 2;
        assertThat(send("GET", base + "/notifications?status=UNREAD", null, 200).toString())
                .containsOnlyOnce(review);
        assertThat(
                        db.queryForObject(
                                """
                                select count(*) from reminder_delivery d join notification n on d.notification_id=n.id
                                join work_item w on w.id=n.work_id where w.source_id=?::uuid
                                """,
                                Integer.class,
                                review))
                .isZero();
    }

    @Test
    void managerInheritsReviewQueue() throws Exception {
        var f = fieldSetup();
        var base = f.path();
        var reviews = base + "/stock-reviews";
        var stock = base + "/stock-events";
        var event = send("GET", stock, null, 200).at("/0/id").asText();
        token = f.worker();
        send("POST", base + "/incidents", f.report(), 201);
        token = f.owner();
        var review =
                post(stock + "/" + event + "/reviews", Map.of("count", 17, "reason", "late"))
                        .asText();
        var resolve = reviews + "/" + review + "/resolve";
        var snapshot = send("GET", reviews, null, 200).at("/0/snapshot").asText();
        var body =
                Map.of("status", "DISMISSED", "reason", "verified original", "snapshot", snapshot);
        var id =
                post(
                                base + "/handovers",
                                Map.of("targetIdentity", "staff" + suffix, "reason", "transfer"))
                        .asText();
        token = f.worker();
        post("/me/handovers/" + id + "/accept", Map.of());
        send("GET", reviews, null, 403);
        var messages = base + "/notifications?status=UNREAD";
        assertThat(send("GET", messages, null, 200).toString()).doesNotContain(review);
        sign("admin");
        version = 2;
        key = UUID.randomUUID().toString();
        var confirm = "/platform/handovers/" + id + "/confirm";
        post(confirm, Map.of());
        post(confirm, Map.of());
        key = null;
        token = f.owner();
        epoch = 2;
        version = 1;
        send("GET", reviews, null, 404);
        send("POST", resolve, body, 404);
        send("GET", messages, null, 404);
        token = f.worker();
        assertThat(send("GET", base + "/work-items?status=PENDING", null, 200).toString())
                .contains(review);
        assertThat(send("GET", messages, null, 200).toString()).containsOnlyOnce(review);
        assertThat(send("GET", reviews, null, 200).at("/0/snapshot").asText()).isEqualTo(snapshot);
        post(resolve, body);
        assertThat(send("GET", base + "/work-items?status=PENDING", null, 200).toString())
                .doesNotContain(review);
        var result = send("GET", reviews, null, 200).get(0);
        assertThat(result.path("resolver").asText()).isEqualTo("staff" + suffix);
        assertThat(result.path("login").asText()).isEqualTo("owner" + suffix);
        assertThat(result.path("status").asText()).isEqualTo("DISMISSED");
    }

    @Test
    void stockReviewLifecycle() throws Exception {
        var f = fieldSetup();
        var stock = f.path() + "/stock-events";
        var reviews = f.path() + "/stock-reviews";
        String event = send("GET", stock, null, 200).at("/0/id").asText();
        var path = stock + "/" + event + "/reviews";
        var body = Map.of("count", 17, "reason", "late");
        send("POST", path, body, 409);
        token = f.worker();
        send("GET", reviews, null, 403);
        send("POST", path, body, 403);
        send("POST", f.path() + "/incidents", f.report(), 201);
        token = f.owner();
        key = UUID.randomUUID().toString();
        var id = post(path, body);
        assertThat(post(path, body)).isEqualTo(id);
        key = null;
        send("POST", path, body, 409);
        var before = send("GET", reviews, null, 200).at("/0/snapshot").asText();
        assertThat(before).contains("INCIDENT").doesNotContain("description");
        assertThat(
                        db.queryForObject(
                                "select count(*) from notification n join work_item w on"
                                        + " n.work_id=w.id where w.source_id=?::uuid",
                                Integer.class,
                                id.asText()))
                .isPositive();
        post(
                stock,
                Map.of(
                        "source",
                        Map.of("batchId", f.batch(), "penId", f.pen(), "version", 1),
                        "count",
                        20,
                        "reason",
                        "out"));
        var blockers = send("GET", f.path() + "/batches/" + f.batch() + "/blockers", null, 200);
        assertThat(blockers.toString()).contains("STOCK_REVIEW");
        var resolve = reviews + "/" + id.asText() + "/resolve";
        send(
                "POST",
                resolve,
                Map.of("status", "VERIFIED", "reason", "checked", "snapshot", before),
                412);
        var after = send("GET", reviews, null, 200).at("/0/snapshot").asText();
        assertThat(after).contains("MOVEMENT");
        var decision = Map.of("status", "VERIFIED", "reason", "checked", "snapshot", after);
        key = UUID.randomUUID().toString();
        assertThat(post(resolve, decision)).isEqualTo(id);
        assertThat(post(resolve, decision)).isEqualTo(id);
        key = null;
        send("POST", resolve, decision, 412);
        assertThat(send("GET", reviews, null, 200).at("/0/status").asText()).isEqualTo("VERIFIED");
        assertThat(
                        db.queryForObject(
                                "select status from work_item where source_id=?::uuid",
                                String.class,
                                id.asText()))
                .isEqualTo("DONE");
        assertThat(
                        db.queryForObject(
                                "select count(*) from stock_event where corrects_id=?::uuid",
                                Integer.class,
                                event))
                .isZero();
        assertThat(send("GET", f.path() + "/audit-events?action=resolve", null, 200).toString())
                .contains("proposed_count");
    }

    @Test
    void archiveChecksPendingWork() throws Exception {
        var f = fieldSetup();
        String base = f.path() + "/batches/" + f.batch(), blockers = base + "/blockers";
        var reason = Map.of("reason", "finished");
        token = f.worker();
        send("GET", blockers, null, 403);
        token = f.owner();
        assertThat(send("GET", blockers, null, 200).at("/0/kind").asText()).isEqualTo("STOCK");
        var plan =
                post(
                                f.path() + "/inspection-plans",
                                Map.of(
                                        "name",
                                        "daily",
                                        "cadenceDays",
                                        1,
                                        "deadlineMinutes",
                                        30,
                                        "memberId",
                                        f.workerId(),
                                        "batchId",
                                        f.batch(),
                                        "penId",
                                        f.pen(),
                                        "checklist",
                                        List.of("check")))
                        .asText();
        dispatch.tick();
        post(
                f.path() + "/stock-events",
                Map.of(
                        "source",
                        Map.of("batchId", f.batch(), "penId", f.pen(), "version", 1),
                        "count",
                        20,
                        "reason",
                        "out"));
        var list = send("GET", blockers, null, 200);
        assertThat(list.at("/0/kind").asText()).isEqualTo("PLAN");
        assertThat(list.at("/1/kind").asText()).isEqualTo("TASK");
        post(f.path() + "/inspection-plans/" + plan + "/pause", reason);
        assertThat(send("POST", base + "/archive", reason, 409).path("code").asText())
                .isEqualTo("BATCH_PENDING");
        var task = send("GET", f.path() + "/inspection-tasks", null, 200).get(0);
        version = task.path("rowVersion").asInt();
        post(f.path() + "/inspection-tasks/" + task.path("id").asText() + "/cancel", reason);
        version = 1;
        assertThat(send("GET", blockers, null, 200).size()).isZero();
        post(base + "/archive", reason);
        assertThat(
                        db.queryForObject(
                                "select status from inspection_plan where id=?::uuid",
                                String.class,
                                plan))
                .isEqualTo("FINISHED");
    }

    @Test
    void stockCorrections() throws Exception {
        var f = fieldSetup();
        var stock = f.path() + "/stock-events";
        var first = send("GET", stock, null, 200).at("/0/id").asText();
        var original = stock + "/" + first + "/corrections";
        var correction = Map.of("count", 18, "reason", "counted");
        token = f.worker();
        send("POST", original, correction, 403);
        token = f.owner();
        version = 1;
        key = UUID.randomUUID().toString();
        var receipt = post(original, correction);
        assertThat(post(original, correction)).isEqualTo(receipt);
        key = null;
        send("POST", original, correction, 412);
        assertThat(
                        send("GET", f.path() + "/audit-events?action=corrections", null, 200)
                                .at("/items/0/changes")
                                .asText())
                .contains("corrects_id", "corrected_count", "resulting_count", first);
        var tag =
                post(
                                f.path() + "/animals",
                                Map.of(
                                        "earTag",
                                        "X-001",
                                        "penId",
                                        f.pen(),
                                        "batchId",
                                        f.batch(),
                                        "locationVersion",
                                        2))
                        .asText();
        String second =
                post(f.path() + "/pens", Map.of("code", "Y", "name", "other", "houseId", f.house()))
                        .asText();
        var source = Map.of("batchId", f.batch(), "penId", f.pen(), "version", 2);
        var move =
                post(
                                stock,
                                Map.of(
                                        "source",
                                        source,
                                        "target",
                                        Map.of("batchId", f.batch(), "penId", second, "version", 0),
                                        "count",
                                        5,
                                        "animalIds",
                                        List.of(tag),
                                        "reason",
                                        "move"))
                        .asText();
        version = 2;
        send("POST", original, correction, 409);
        send("POST", original, Map.of("count", 19, "reason", "late"), 409);
        var undo = stock + "/" + move + "/corrections";
        version = 1;
        post(undo, Map.of("count", 3, "reason", "adjust"));
        assertThat(
                        db.queryForObject(
                                "select sum(head_count) from batch_balance where farm_id=?::uuid",
                                Integer.class,
                                f.farm()))
                .isEqualTo(18);
        version = 2;
        var reverse = Map.of("count", 0, "reason", "wrong pen");
        post(undo, reverse);
        version = 3;
        send("POST", undo, Map.of("count", 1, "reason", "again"), 409);
        assertThat(
                        db.queryForObject(
                                "select pen_id::text from animal_assignment where animal_id=?::uuid"
                                        + " and to_at is null",
                                String.class,
                                tag))
                .isEqualTo(f.pen());
        var ledger = send("GET", stock, null, 200);
        assertThat(ledger.toString()).contains("CORRECTION", move, "X-001");
        var exit =
                post(
                                stock,
                                Map.of(
                                        "source",
                                        Map.of(
                                                "batchId", f.batch(), "penId", f.pen(), "version",
                                                5),
                                        "count",
                                        1,
                                        "animalIds",
                                        List.of(tag),
                                        "reason",
                                        "out"))
                        .asText();
        version = 1;
        post(stock + "/" + exit + "/corrections", reverse);
        assertThat(
                        db.queryForObject(
                                "select status from animal where id=?::uuid", String.class, tag))
                .isEqualTo("ACTIVE");
    }

    @Test
    void stockCorrectionAfterIncident() throws Exception {
        var f = fieldSetup();
        var stock = f.path() + "/stock-events";
        var original = send("GET", stock, null, 200).at("/0/id").asText();
        claim(f);
        token = f.owner();
        version = 1;
        var response =
                send(
                        "POST",
                        stock + "/" + original + "/corrections",
                        Map.of("count", 17, "reason", "late"),
                        409);
        assertThat(response.toString()).contains("STOCK_HISTORY_CONFLICT");
    }

    @Test
    void animalTransfers() throws Exception {
        var f = fieldSetup();
        var path = f.path();
        var animals = path + "/animals";
        var stock = path + "/stock-events";
        var input =
                Map.of(
                        "earTag",
                        "P-01",
                        "penId",
                        f.pen(),
                        "batchId",
                        f.batch(),
                        "locationVersion",
                        1);
        token = f.worker();
        send("POST", animals, input, 403);
        token = f.owner();
        var tag = post(animals, input).asText();
        String url = animals + "/" + tag;
        var animal = send("GET", url, null, 200);
        var assignment = animal.path("assignmentId").asText();
        var weigh = url + "/weights";
        var inputKg = Map.of("kg", 12.345, "assignmentId", assignment);
        version = animal.path("rowVersion").asInt();
        send("POST", weigh, Map.of("kg", 0, "assignmentId", assignment), 422);
        send("POST", weigh, Map.of("kg", 1, "assignmentId", UUID.randomUUID()), 412);
        token = f.worker();
        send("POST", weigh, inputKg, 403);
        token = f.owner();
        key = UUID.randomUUID().toString();
        var point = post(weigh, inputKg);
        assertThat(post(weigh, inputKg)).isEqualTo(point);
        key = null;
        var weights = send("GET", url, null, 200).path("weights");
        assertThat(weights.size()).isOne();
        assertThat(weights.at("/0/kg").asDouble()).isEqualTo(12.345);
        send(
                "POST",
                animals,
                Map.of(
                        "earTag",
                        "p-01",
                        "penId",
                        f.pen(),
                        "batchId",
                        f.batch(),
                        "locationVersion",
                        1),
                409);
        var incident = claim(f);
        post(incident + "/open-case", Map.of("reason", "check"));
        var c = send("GET", url, null, 200).at("/candidates/0");
        var link =
                Map.of(
                        "caseId",
                        c.get("caseId").asText(),
                        "incidentId",
                        c.get("incidentId").asText());
        version = 1;
        token = f.owner();
        send("POST", url + "/cases", link, 404);
        var late =
                post(
                                animals,
                                Map.of(
                                        "earTag",
                                        "P-02",
                                        "penId",
                                        f.pen(),
                                        "batchId",
                                        f.batch(),
                                        "locationVersion",
                                        1))
                        .asText();
        token = f.vet();
        send("POST", animals + "/" + late + "/cases", link, 404);
        post(url + "/cases", link);
        send("POST", url + "/cases", link, 412);
        assertThat(
                        send("GET", path + "/cases/" + link.get("caseId"), null, 200)
                                .at("/animals/0/earTag")
                                .asText())
                .isEqualTo("P-01");
        token = f.worker();
        assertThat(send("GET", url, null, 200).get("cases").size()).isZero();
        token = f.owner();
        assertThat(send("GET", url, null, 200).at("/cases/0/caseId").isNull()).isTrue();
        var house = post(path + "/houses", Map.of("code", "H2", "name", "private")).asText();
        var pen =
                post(path + "/pens", Map.of("code", "Q", "name", "other", "houseId", house))
                        .asText();
        var batch = post(path + "/batches", Map.of("code", "NEW")).asText();
        var movement = new HashMap<String, Object>();
        movement.put("source", Map.of("batchId", f.batch(), "penId", f.pen(), "version", 1));
        movement.put("target", Map.of("batchId", batch, "penId", pen, "version", 0));
        movement.put("count", 19);
        movement.put("reason", "split");
        send("POST", stock, movement, 409);
        movement.put("animalIds", List.of(tag, tag));
        send("POST", stock, movement, 422);
        movement.put("animalIds", List.of(UUID.randomUUID()));
        send("POST", stock, movement, 409);
        movement.put("animalIds", List.of(tag));
        key = UUID.randomUUID().toString();
        var receipt = post(stock, movement);
        assertThat(post(stock, movement)).isEqualTo(receipt);
        key = null;
        var history = send("GET", url, null, 200).get("history");
        assertThat(history.size()).isEqualTo(2);
        assertThat(history.at("/0/inboundId").asText()).isEqualTo(receipt.asText());
        assertThat(history.at("/1/outboundId").asText()).isEqualTo(receipt.asText());
        assertThat(history.at("/1/toAt")).isEqualTo(history.at("/0/fromAt"));
        assertThat(
                        db.queryForObject(
                                "select sum(head_count) from batch_balance where farm_id=?",
                                Long.class,
                                UUID.fromString(f.farm())))
                .isEqualTo(20L);
        send(
                "POST",
                animals,
                Map.of(
                        "earTag",
                        "P-03",
                        "penId",
                        f.pen(),
                        "batchId",
                        f.batch(),
                        "locationVersion",
                        2),
                409);
        token = f.worker();
        send("GET", url, null, 404);
        assertThat(send("GET", animals, null, 200).size()).isOne();
        token = f.vet();
        send("GET", url, null, 404);
        token = f.owner();
        post(
                stock,
                Map.of(
                        "source",
                        Map.of("batchId", batch, "penId", pen, "version", 1),
                        "count",
                        1,
                        "animalIds",
                        List.of(tag),
                        "reason",
                        "out"));
        assertThat(send("GET", url, null, 200).get("status").asText()).isEqualTo("EXITED");
        assertThat(
                        db.queryForObject(
                                "select sum(head_count) from batch_balance where farm_id=?",
                                Long.class,
                                UUID.fromString(f.farm())))
                .isEqualTo(19L);
        db.execute("set constraints all immediate");
    }

    @Test
    void reporterWithdrawsBeforeFirstClaim() throws Exception {
        var f = fieldSetup();
        token = f.worker();
        var report = f.report();
        report.put("priority", "NORMAL");
        report.put("attachmentPending", true);
        String root = f.path() + "/incidents";
        String id = send("POST", root, report, 201).get("id").asText();
        String path = root + "/" + id;
        String withdraw = path + "/withdraw";
        var reason = Map.of("reason", "wrong pen");
        version = 1;
        assertThat(send("GET", path, null, 200).path("canWithdraw").asBoolean()).isTrue();
        send("POST", withdraw, Map.of("reason", " "), 422);
        send("POST", withdraw, Map.of("reason", "x".repeat(241)), 422);
        send("POST", "/farms/" + UUID.randomUUID() + "/incidents/" + id + "/withdraw", reason, 404);
        token = f.owner();
        send("POST", withdraw, reason, 404);
        post(path + "/assign", Map.of("memberId", f.vetId(), "reason", "dispatch"));
        token = f.vet();
        send("POST", withdraw, reason, 403);
        token = f.worker();
        send("POST", withdraw, reason, 412);
        version = 2;
        key = UUID.randomUUID().toString();
        post(withdraw, reason);
        post(withdraw, reason);
        send("POST", withdraw, Map.of("reason", "other"), 409);
        key = null;
        version = 3;
        var result = send("GET", path, null, 200);
        assertThat(result.path("status").asText()).isEqualTo("WITHDRAWN");
        assertThat(result.path("canWithdraw").asBoolean()).isFalse();
        assertThat(result.path("attachmentPending").asBoolean()).isFalse();
        assertThat(result.at("/events/0/note").asText()).isEqualTo("wrong pen");
        assertThat(send("GET", f.path() + "/notifications", null, 200).toString()).contains("TRIAGE_WITHDRAW");
        send("POST", withdraw, reason, 409);
        send("POST", path + "/supplements", Map.of("description", "late"), 409);
        token = f.vet();
        send("POST", path + "/claim", Map.of(), 409);
        assertThat(db.queryForObject("select count(*) from incident_event where incident_id=?::uuid and action='WITHDRAW'", Integer.class, id)).isOne();
        assertThat(db.queryForObject("select count(*) from audit_event where subject=?::uuid and reason='wrong pen' and outcome='SUCCESS'", Integer.class, id)).isOne();
        assertThat(db.queryForObject("select count(*) from notification n join work_item w on w.id=n.work_id where w.source_id=?::uuid and w.status='CANCELLED' and n.event='CANCELLED'", Integer.class, id)).isEqualTo(2);
        token = f.worker();
        version = 1;
        var urgent = send("POST", root, f.report(), 201);
        send("POST", root + "/" + urgent.get("id").asText() + "/withdraw", reason, 409);
        var normal = f.report();
        normal.put("priority", "NORMAL");
        String claimed = root + "/" + send("POST", root, normal, 201).get("id").asText();
        token = f.owner();
        post(claimed + "/assign", Map.of("memberId", f.vetId(), "reason", "shift"));
        token = f.vet();
        version = 2;
        post(claimed + "/claim", Map.of());
        version = 3;
        token = f.worker();
        send("POST", claimed + "/withdraw", reason, 409);
        token = f.vet();
        post(claimed + "/transfer", Map.of("reason", "handover"));
        version = 4;
        token = f.worker();
        send("POST", claimed + "/withdraw", reason, 409);
        String conv = f.path() + "/conversations";
        var thread = post(conv, Map.of("title", "withdrawn", "windowDays", 7)).asText();
        var answer = send("POST", conv + "/" + thread + "/answers", Map.of("question", "reports"), 202);
        answerWorker.tick();
        var snapshot = f.path() + "/messages/" + answer.get("messageId").asText() + "/citations/D1";
        var counts = json.readTree(send("GET", snapshot, null, 200).get("facts").asText());
        assertThat(counts.get("reports").asInt()).isEqualTo(3);
        assertThat(counts.get("effective").asInt()).isEqualTo(2);
        assertThat(counts.get("effectiveUrgent").asInt()).isOne();
        var historyPath = conv + "/" + thread + "/messages?limit=1";
        assertThat(send("GET", historyPath, null, 200).at("/0/sequence").asInt()).isEqualTo(2);
        assertThat(send("GET", historyPath + "&beforeSequence=2", null, 200).at("/0/sequence").asInt()).isOne();
        send("GET", conv + "/" + thread + "/messages?limit=101", null, 422);
        send("GET", historyPath + "&beforeSequence=0", null, 422);
        assertThat(counts.get("withdrawn").asInt()).isOne();
        assertThat(counts.get("duplicate").asInt()).isZero();
        token = f.owner();
        send("GET", snapshot, null, 404);
    }

    @Test
    void triageAndReview() throws Exception {
        var f = fieldSetup();
        String path = claim(f);
        post(path + "/request-info", Map.of("reason", "missing"));
        version++;
        send("POST", path + "/supplements", Map.of("description", "extra"), 403);
        token = f.worker();
        assertThat(send("GET", path, null, 200).toString()).contains("missing", "NEEDS_INFO");
        post(path + "/supplements", Map.of("description", "extra"));
        version++;
        token = f.vet();
        post(path + "/close", Map.of("reason", "private", "feedback", "public"));
        token = f.worker();
        assertThat(send("GET", path, null, 200).toString())
                .contains("public")
                .doesNotContain("private");
        version++;
        post(path + "/request-review", Map.of("reason", "again"));
        version++;
        token = f.vet();
        post(path + "/reopen", Map.of("reason", "review"));
        version++;
        post(path + "/transfer", Map.of("reason", "shift"));
        send("GET", path, null, 404);
        token = f.owner();
        assertThat(send("GET", path, null, 200).toString()).contains("UNASSIGNED");
    }

    @Autowired com.linyi.pighealth.health.mapper.IncidentServiceMapper perfIncidentMapper;
    @Autowired com.linyi.pighealth.farm.mapper.DashboardMapper perfDashboardMapper;
    @Autowired org.springframework.transaction.PlatformTransactionManager perfTransactions;

    @Test
    void boundedReadPlanningPreservesAuthorizedIncidentAndDashboardResults() throws Exception {
        var f = fieldSetup();
        claim(f); // Existing vetted fixture: real report, stock position, work queue, claim.
        token = f.worker();
        send("POST", f.path() + "/incidents", f.report(), 201);
        UUID farm = UUID.fromString(f.farm());
        java.time.OffsetDateTime now = java.time.OffsetDateTime.now();
        var first = now.toLocalDate().minusDays(6);
        var last = now.toLocalDate();
        for (String name : List.of("owner", "staff", "admin", "no_authorization")) {
            boolean manager = name.equals("owner");
            UUID actor = name.equals("no_authorization") ? UUID.randomUUID()
                    : db.queryForObject("select id from account where login_norm=?", UUID.class, name + suffix);
            var q = new com.linyi.pighealth.farm.mapper.DashboardMapper.Parameters(
                    farm, actor, manager, UUID.fromString(f.house()), now.minusDays(7),
                    now.plusDays(1), now, "UTC", first, last);
            db.execute("set local join_collapse_limit=8");
            db.execute("set local from_collapse_limit=8");
            var expectedRows = perfIncidentMapper.findIncidents(actor, farm, manager);
            var expectedSummary = perfDashboardMapper.summary(q);
            assertThat(perfIncidentMapper.constrainReadPlanning()).isEqualTo("4/4");
            assertThat(perfIncidentMapper.findIncidents(actor, farm, manager)).isEqualTo(expectedRows);
            for (var row : expectedRows) {
                var id = (UUID) row.get("id");
                assertThat(perfIncidentMapper.findVisibleIncident(actor, farm, manager, id))
                        .containsExactly(row);
                assertThat(perfIncidentMapper.findVisibleIncident(UUID.randomUUID(), farm, false, id))
                        .isEmpty();
                assertThat(perfIncidentMapper.findVisibleIncident(actor, UUID.randomUUID(), manager, id))
                        .isEmpty();
            }
            // Each bounded mapper call flushes the session-local MyBatis result cache, so
            // the comparison executes again with the alternative join order.
            assertThat(perfDashboardMapper.constrainReadPlanning()).isEqualTo("4/4");
            assertThat(perfDashboardMapper.summary(q)).isEqualTo(expectedSummary);
            if (manager) assertThat(expectedRows).hasSize(2);
            if (name.equals("no_authorization")) {
                assertThat(expectedRows).isEmpty();
                assertThat(expectedSummary).isEqualTo(new com.linyi.pighealth.farm.mapper.DashboardMapper.Summary(
                        0, 0, 0, 0, 0, 0, 0, null, 0, 0));
            }
        }
        // A separate production-like transaction must not inherit SET LOCAL from a
        // prior pooled request, even where the same physical backend is reused.
        var tx = new org.springframework.transaction.support.TransactionTemplate(perfTransactions);
        tx.setPropagationBehavior(org.springframework.transaction.TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        String baseline = tx.execute(status -> db.queryForObject(
                "select current_setting('join_collapse_limit')||'/'||current_setting('from_collapse_limit')",
                String.class));
        tx.executeWithoutResult(status -> assertThat(perfIncidentMapper.constrainReadPlanning()).isEqualTo("4/4"));
        String subsequent = tx.execute(status -> db.queryForObject(
                "select current_setting('join_collapse_limit')||'/'||current_setting('from_collapse_limit')",
                String.class));
        assertThat(subsequent).isEqualTo(baseline);
    }

    @Test
    void latestConfirmationControlsPlan() throws Exception {
        var f = fieldSetup();
        var incident = claim(f);
        post(incident + "/open-case", Map.of("reason", "new"));
        var path =
                f.path()
                        + "/cases/"
                        + send("GET", f.path() + "/casebook", null, 200).at("/0/id").asText();
        var first = prepareScopedPlan(f.path(), path);
        version = 3;
        var latest = post(path + "/notes", Map.of("kind", "CONFIRMATION", "body", "rechecked"));
        var detail = send("GET", path, null, 200);
        assertThat(detail.path("notes").size()).isEqualTo(2);
        for (var note : detail.path("notes"))
            assertThat(note.path("currentConfirmation").asBoolean())
                    .isEqualTo(note.path("id").equals(latest));
        assertThat(detail.at("/plans/0/confirmationId")).isNotEqualTo(latest);
        version = 1;
        assertThat(
                        send("POST", first + "/sign", Map.of("caseVersion", 4), 409)
                                .path("code")
                                .asText())
                .isEqualTo("RECHECK_PLAN");
        assertThat(
                        db.queryForObject(
                                "select count(*) from execution_task where farm_id=?::uuid",
                                Integer.class,
                                f.farm()))
                .isZero();
        version = send("GET", path, null, 200).path("rowVersion").asInt();
        var now = java.time.OffsetDateTime.now();
        var source = detail.at("/sources/0");
        var next =
                post(
                        path + "/plans",
                        Map.of(
                                "incidentId",
                                source.path("id").asText(),
                                "locationVersion",
                                source.path("locationVersion").asLong(),
                                "memberId",
                                f.workerId(),
                                "body",
                                "updated",
                                "feedbackRequired",
                                "report",
                                "dueAt",
                                now.plusHours(1),
                                "followUpDueAt",
                                now.plusHours(2),
                                "reason",
                                "recheck"));
        var newer = f.path() + "/plans/" + next.asText();
        detail = send("GET", path, null, 200);
        assertThat(detail.at("/plans/0/confirmationId")).isEqualTo(latest);
        int current = detail.path("rowVersion").asInt();
        version = 1;
        post(newer + "/sign", Map.of("caseVersion", current));
        version = 2;
        post(newer + "/pause", Map.of("caseVersion", current + 1, "reason", "verify"));
        version = current + 2;
        post(path + "/notes", Map.of("kind", "CONFIRMATION", "body", "changed"));
        version = 3;
        assertThat(
                        send(
                                        "POST",
                                        newer + "/resume",
                                        Map.of("caseVersion", current + 3, "reason", "check"),
                                        409)
                                .path("code")
                                .asText())
                .isEqualTo("RECHECK_PLAN");
        assertThat(send("GET", path, null, 200).at("/plans/0/status").asText()).isEqualTo("PAUSED");
    }

    @Test
    void triageCase() throws Exception {
        var f = fieldSetup();
        var path = claim(f);
        var other = claim(f);
        var link =
                Map.of(
                        "targetIncidentId",
                        path.substring(path.lastIndexOf('/') + 1),
                        "reason",
                        "duplicate");
        send("POST", path + "/link", link, 404);
        post(other + "/link", link);
        post(path + "/open-case", Map.of("reason", "new"));
        var cases = send("GET", f.path() + "/cases", null, 200);
        assertThat(cases.size()).isOne();
        var third = claim(f);
        post(
                third + "/open-case",
                Map.of("reason", "related", "caseId", cases.get(0).get("id").asText()));
        token = f.worker();
        assertThat(send("GET", other, null, 200).get("originalStatus").asText())
                .isEqualTo("IN_CASE");
        assertThat(send("GET", f.path() + "/cases", null, 200).size()).isZero();
    }

    @Test
    void infoAssignmentAndNotices() throws Exception {
        var f = fieldSetup();
        var path = claim(f);
        post(path + "/request-info", Map.of("reason", "missing"));
        version++;
        token = f.owner();
        send(
                "POST",
                path + "/info-reassign",
                Map.of("reason", "handoff", "memberId", f.vetId()),
                422);
        post(path + "/info-reassign", Map.of("reason", "handoff", "memberId", f.workerId()));
        token = f.worker();
        assertThat(send("GET", f.path() + "/notifications", null, 200).toString())
                .contains("TRIAGE_CLAIM", "INFO");
        assertThat(send("GET", f.path() + "/work-items?status=PENDING", null, 200).toString())
                .contains("INFO")
                .doesNotContain("INCIDENT");
        version++;
        post(path + "/supplements", Map.of("description", "returned"));
        token = f.vet();
        assertThat(send("GET", f.path() + "/notifications", null, 200).toString())
                .contains("SUPPLEMENT_");
        assertThat(send("GET", path, null, 200).get("status").asText()).isEqualTo("IN_TRIAGE");
    }

    @Test
    void wechatBinding() throws Exception {
        var f = fieldSetup();
        String auth = "/auth/wechat-sessions", bindings = "/me/wechat-bindings";
        var subject =
                new com.linyi.pighealth.system.integration.WechatGateway.Subject("demo", "synthetic-identity");
        org.mockito.Mockito.when(wechat.exchange(org.mockito.ArgumentMatchers.anyString()))
                .thenReturn(subject);
        var login = Map.of("code", "code");
        send("POST", auth, login, 401);
        var proof =
                new HashMap<String, Object>(
                        Map.of(
                                "login",
                                "staff" + suffix,
                                "password",
                                "invalid",
                                "code",
                                "first",
                                "bind",
                                true));
        send("POST", auth, proof, 401);
        proof.put("password", password);
        var initial = send("POST", auth, proof, 201);
        token = initial.get("accessToken").asText();
        epoch = 1;
        var list = send("GET", bindings, null, 200);
        assertThat(list.size()).isOne();
        assertThat(list.toString()).doesNotContain("synthetic-identity");
        String id = list.get(0).get("id").asText();
        select(f.farm());
        var consent = Map.of("code","fresh","templateId","demo-template");
        String reminder=f.path()+"/wechat-reminders";
        org.mockito.Mockito.when(sender.enabled()).thenReturn(true);
        org.mockito.Mockito.when(sender.app()).thenReturn("demo");
        org.mockito.Mockito.when(sender.template()).thenReturn("demo-template");
        org.mockito.Mockito.when(sender.send("synthetic-recipient")).thenReturn("ACCEPTED");
        org.mockito.Mockito.when(wechat.recipient("fresh")).thenReturn(
            new com.linyi.pighealth.system.integration.WechatGateway.Recipient(subject,"synthetic-recipient"));
        send("POST",reminder,Map.of("code","fresh","templateId","wrong"),422);
        String mobile=token;
        token=f.worker();
        send("POST",reminder,consent,403);
        token=mobile;
        send("POST",reminder,consent,204);
        assertThat(db.queryForObject("select envelope from wechat_once where binding_id=?::uuid",String.class,id))
                .doesNotContain("synthetic-recipient");
        db.update("update wechat_once set granted_at=now()-interval '1 minute' where binding_id=?::uuid",id);
        db.update("""
            insert into work_item(space,farm_id,kind,title,assignee,role,pen_id,due_at)
            select 'FARM',?::uuid,'DUTY','QA',account_id,'WORKER',?::uuid,now()+interval '1 day'
            from identity_binding where id=?::uuid
            """,f.farm(),f.pen(),id);
        wxReminders.dispatch();
        wxReminders.dispatch();
        org.mockito.Mockito.verify(sender).send("synthetic-recipient");
        assertThat(db.queryForObject("select state from wechat_once where binding_id=?::uuid and envelope is null",String.class,id)).isEqualTo("ACCEPTED");
        send("GET", "/review-assignments", null, 403);
        String first = token;
        String path =
                f.path()
                        + "/incidents/"
                        + send("POST", f.path() + "/incidents", f.report(), 201).get("id").asText();
        token = f.owner();
        version = 1;
        key = UUID.randomUUID().toString();
        post(path + "/assign", Map.of("memberId", f.vetId(), "reason", "recovery"));
        String receipt = f.path() + "/command-receipts/" + key;
        key = null;
        send("GET", receipt, null, 200);
        token = first;
        send("GET", receipt, null, 404);
        token = f.owner();
        send("DELETE", bindings + "/" + id, null, 404);
        proof.put("login", "owner" + suffix);
        send("POST", auth, proof, 409);
        token = send("POST", auth, login, 201).get("accessToken").asText();
        epoch = 1;
        send("DELETE", bindings + "/" + id, null, 204);
        send("GET", "/me", null, 401);
        token = first;
        send("GET", "/me", null, 401);
        token = f.worker();
        epoch = 2;
        send("GET", "/me", null, 200);
        send("POST", auth, login, 401);
    }

    @org.springframework.test.context.bean.override.mockito.MockitoBean
    com.linyi.pighealth.system.integration.WechatGateway wechat;
    @org.springframework.test.context.bean.override.mockito.MockitoBean
    com.linyi.pighealth.system.integration.WechatSender sender;
    @Autowired com.linyi.pighealth.system.service.WechatReminders wxReminders;

    @Test
    void businessAdoption() throws Exception {
        var f = fieldSetup();
        sign("admin");
        assertThat(send("GET", "/platform/dashboard", null, 200).has("jobs")).isTrue();
        var chat = liveProfile("CHAT", f.farm());
        var wrong = liveProfile("CHAT");
        epoch = 2;
        var incident = claim(f);
        assertThat(send("GET", f.path() + "/dashboard", null, 200).at("/acceptance/total").asInt())
                .isOne();
        assertThat(
                        send("GET", f.path() + "/reports/acceptance", null, 200)
                                .at("/items/0/seconds")
                                .isNumber())
                .isTrue();
        String conv = f.path() + "/conversations";
        token = f.owner();
        var stats =
                post(conv, Map.of("title", "reports", "windowDays", 7, "houseId", f.house()))
                        .asText();
        var report =
                send("POST", conv + "/" + stats + "/answers", Map.of("question", "reports"), 202);
        answerWorker.tick();
        var fact =
                send(
                        "GET",
                        f.path()
                                + "/messages/"
                                + report.get("messageId").asText()
                                + "/citations/D1",
                        null,
                        200);
        var counts = json.readTree(fact.get("facts").asText());
        assertThat(counts.get("reports").asInt()).isOne();
        assertThat(counts.get("effective").asInt()).isOne();
        assertThat(counts.get("withdrawn").asInt()).isZero();
        assertThat(counts.get("duplicate").asInt()).isZero();
        token = f.vet();
        version = 3;
        post(incident + "/open-case", Map.of("reason", "check"));
        var entry = send("GET", f.path() + "/casebook", null, 200).get(0);
        var caseId = entry.get("id").asText();
        var path = f.path() + "/cases/" + caseId;
        var create = Map.of("title", "case", "caseId", caseId);
        token = f.worker();
        send("POST", conv, create, 404);
        token = f.vet();
        var session = post(conv, create).asText();
        var asks = conv + "/" + session + "/answers";
        send("POST", asks, Map.of("question", "case", "chatProfileId", wrong), 403);
        var run = send("POST", asks, Map.of("question", "case", "chatProfileId", chat), 202);
        answerWorker.tick();
        var msg = run.get("messageId").asText();
        var answer = send("GET", f.path() + "/answer-runs/" + run.get("runId").asText(), null, 200);
        assertThat(answer.get("status").asText()).as(answer.toString()).isEqualTo("COMPLETED");
        var draft =
                new HashMap<String, Object>(
                        Map.of(
                                "messageId",
                                msg,
                                "editedText",
                                "reviewed",
                                "selectedEvidence",
                                List.of("D1"),
                                "confirmed",
                                false));
        version = 1;
        send("POST", path + "/adoptions", draft, 422);
        draft.put("confirmed", true);
        token = f.worker();
        send("POST", path + "/adoptions", draft, 404);
        token = f.vet();
        draft.put("editedText", "unknown [K5]");
        send("POST", path + "/adoptions", draft, 422);
        draft.put("editedText", "reviewed [D1]");
        post(path + "/adoptions", draft);
        var after = send("GET", path, null, 200);
        assertThat(after.at("/notes/0/kind").asText()).isEqualTo("AI_DRAFT");
        assertThat(after.get("plans").size()).isZero();
        version = 2;
        send("POST", path + "/adoptions", draft, 412);
    }

    @Test
    void manualPlanLifecycle() throws Exception {
        var f = fieldSetup();
        db.update(
                "insert into account(login_norm,password_hash,admin) select ?,password_hash,false"
                        + " from account where login_norm=?",
                "relief" + suffix,
                "staff" + suffix);
        var invite =
                post(
                        f.path() + "/invitations",
                        Map.of(
                                "targetIdentity",
                                "relief" + suffix,
                                "bindings",
                                List.of(Map.of("role", "WORKER", "houseId", f.house()))));
        String relief = sign("relief");
        accept(invite);
        select(f.farm());
        var replacement =
                db.queryForObject(
                        "select m.id from membership m join account a on a.id=m.account_id where"
                                + " a.login_norm=? and m.farm_id=?::uuid",
                        UUID.class,
                        "relief" + suffix,
                        f.farm());
        var incident = claim(f);
        post(incident + "/open-case", Map.of("reason", "check"));
        var entry = send("GET", f.path() + "/casebook", null, 200).get(0);
        String path = f.path() + "/cases/" + entry.get("id").asText();
        token = f.worker();
        send("GET", path, null, 404);
        token = f.vet();
        version = 1;
        var ready =
                Map.of(
                        "findings",
                        "checked",
                        "remaining",
                        "none",
                        "nextSteps",
                        "observe",
                        "decision",
                        "READY");
        send("POST", path + "/follow-ups", ready, 409);
        var source = send("GET", path, null, 200).at("/sources/0");
        post(path + "/notes", Map.of("kind", "CONFIRMATION", "body", "confirmed"));
        var now = java.time.OffsetDateTime.now();
        var draft =
                Map.of(
                        "incidentId",
                        source.get("id").asText(),
                        "locationVersion",
                        source.get("locationVersion").asLong(),
                        "memberId",
                        f.workerId(),
                        "body",
                        "observe",
                        "feedbackRequired",
                        "record",
                        "dueAt",
                        now.plusHours(2).toString(),
                        "followUpDueAt",
                        now.plusHours(5).toString(),
                        "reason",
                        "reviewed");
        version = 2;
        String plan = f.path() + "/plans/" + post(path + "/plans", draft).asText();
        token = f.worker();
        assertThat(send("GET", f.path() + "/work-items", null, 200).toString())
                .doesNotContain("EXECUTION");
        token = f.vet();
        version = 1;
        send("POST", plan + "/sign", Map.of("caseVersion", 2), 412);
        post(plan + "/sign", Map.of("caseVersion", 3));
        token = f.worker();
        assertThat(send("GET", f.path() + "/work-items", null, 200).toString())
                .contains("EXECUTION");
        token = f.vet();
        version = 2;
        post(plan + "/pause", Map.of("caseVersion", 4, "reason", "verify"));
        version = 3;
        post(plan + "/resume", Map.of("caseVersion", 5, "reason", "ok"));
        version = 6;
        var newer = f.path() + "/plans/" + post(path + "/plans", draft).asText();
        version = 1;
        post(newer + "/supersede", Map.of("caseVersion", 7));
        var plans = send("GET", path, null, 200).get("plans");
        assertThat(plans.at("/0/status").asText()).isEqualTo("ACTIVE");
        assertThat(plans.at("/1/status").asText()).isEqualTo("SUPERSEDED");
        token = f.worker();
        var tasks = send("GET", f.path() + "/care-tasks", null, 200);
        assertThat(tasks.size()).isEqualTo(2);
        String live = "", old = "";
        for (var task : tasks) {
            String route = f.path() + "/care-tasks/" + task.get("id").asText();
            if (task.get("revision").asInt() == 2) live = route;
            else old = route;
        }
        var feedback = new HashMap<String, Object>();
        feedback.put("occurredAt", java.time.OffsetDateTime.now().toString());
        feedback.put("actualTarget", "P");
        feedback.put("completedItems", "check");
        feedback.put("result", "done");
        feedback.put("complete", false);
        send("POST", old + "/executions", feedback, 412);
        var historical = post(old + "/late-feedback", feedback);
        assertThat(send("GET", old, null, 200).at("/records/0/verificationStatus").asText())
                .isEqualTo("PENDING");
        var verification = Map.of("recordId", historical.asText(), "reason", "checked");
        version = send("GET", old, null, 200).get("rowVersion").asInt();
        send("POST", old + "/verify", verification, 403);
        token = f.vet();
        post(old + "/verify", verification);
        assertThat(send("GET", old, null, 200).at("/records/0/verificationStatus").asText())
                .isEqualTo("VERIFIED");
        version = 1;
        token = f.owner();
        send("POST", live + "/start", Map.of(), 403);
        token = f.worker();
        post(live + "/start", Map.of());
        version = 2;
        post(live + "/executions", feedback);
        version++;
        feedback.put("reason", "blocked");
        post(live + "/block", feedback);
        token = f.vet();
        int previous = version;
        version = send("GET", path, null, 200).get("rowVersion").asInt();
        send("POST", path + "/close", Map.of("summary", "no", "conclusion", "no"), 409);
        version = previous;
        version++;
        token = f.owner();
        assertThat(send("GET", live, null, 200).toString())
                .contains("BLOCKED")
                .doesNotContain("observe");
        post(live + "/assign", Map.of("memberId", replacement, "reason", "shift change"));
        token = f.worker();
        version++;
        send("GET", live, null, 404);
        send("POST", live + "/executions", feedback, 404);
        token = relief;
        var transferred = send("GET", live, null, 200);
        assertThat(transferred.path("records").toString())
                .contains("staff" + suffix, "blocked", "check", "shift change");
        post(live + "/start", Map.of());
        version++;
        feedback.put("complete", true);
        post(live + "/executions", feedback);
        assertThat(send("GET", live, null, 200).get("status").asText()).isEqualTo("DONE");
        token = f.vet();
        var finished = send("GET", path, null, 200);
        assertThat(finished.get("phase").asText()).isEqualTo("REVIEW");
        assertThat(send("GET", f.path() + "/dashboard", null, 200).at("/reviews/total").asInt())
                .isOne();
        assertThat(send("GET", f.path() + "/reports/reviews", null, 200).at("/items/0/id").asText())
                .isEqualTo(entry.get("id").asText());
        token = f.owner();
        assertThat(
                        send("GET", f.path() + "/reports/reviews", null, 200)
                                .at("/items/0/readable")
                                .asBoolean())
                .isFalse();
        token = f.worker();
        assertThat(send("GET", f.path() + "/reports/reviews", null, 200).get("total").asInt())
                .isZero();
        token = f.vet();
        version = finished.get("rowVersion").asInt();
        var close = Map.of("summary", "visible summary", "conclusion", "private details");
        send("POST", path + "/close", close, 409);
        post(
                path + "/follow-ups",
                Map.of(
                        "findings",
                        "checked",
                        "remaining",
                        "more",
                        "nextSteps",
                        "review",
                        "decision",
                        "CONTINUE"));
        version++;
        assertThat(send("GET", path, null, 200).path("phase").asText()).isEqualTo("ASSESSMENT");
        send("POST", path + "/close", close, 409);
        send("POST", path + "/follow-ups", ready, 409);
        var multi = new HashMap<String, Object>(draft);
        multi.put(
                "additionalTasks",
                List.of(
                        Map.of(
                                "body",
                                "other",
                                "feedbackRequired",
                                "log",
                                "dueAt",
                                now.plusHours(6).toString())));
        send("POST", path + "/plans", multi, 422);
        multi.put(
                "additionalTasks",
                List.of(
                        Map.of(
                                "body",
                                "other",
                                "feedbackRequired",
                                "log",
                                "dueAt",
                                now.plusHours(4).toString(),
                                "memberId",
                                replacement)));
        var next = f.path() + "/plans/" + post(path + "/plans", multi).asText();
        var currentPlan = send("GET", path, null, 200).at("/plans/0");
        assertThat(currentPlan.path("content").asText()).isEqualTo("observe");
        assertThat(currentPlan.path("feedbackRequired").asText()).isEqualTo("record");
        assertThat(currentPlan.path("additionalTasks").size()).isOne();
        assertThat(currentPlan.at("/additionalTasks/0/content").asText())
                .isEqualTo("other");
        int nextCaseVersion = version + 1;
        version = 1;
        post(next + "/sign", Map.of("caseVersion", nextCaseVersion));
        token = f.worker();
        String lastTask = null;
        for (var t : send("GET", f.path() + "/care-tasks", null, 200))
            if (t.path("revision").asInt() == 3)
                lastTask = f.path() + "/care-tasks/" + t.path("id").asText();
        assertThat(lastTask).isNotNull();
        post(lastTask + "/start", Map.of());
        version++;
        feedback.put("occurredAt", java.time.OffsetDateTime.now().toString());
        post(lastTask + "/executions", feedback);
        token = f.vet();
        var partial = send("GET", path, null, 200);
        assertThat(partial.path("phase").asText()).isEqualTo("ACTIVE");
        version = partial.path("rowVersion").asInt();
        send("POST", path + "/follow-ups", ready, 409);
        token = relief;
        String another = null;
        for (var t : send("GET", f.path() + "/care-tasks", null, 200))
            if (t.path("revision").asInt() == 3) {
                assertThat(t.path("ordinal").asInt()).isEqualTo(2);
                assertThat(t.path("content").asText()).isEqualTo("other");
                another = f.path() + "/care-tasks/" + t.path("id").asText();
            }
        assertThat(another).isNotNull();
        send("GET", lastTask, null, 404);
        token = f.worker();
        send("GET", another, null, 404);
        token = relief;
        version = 1;
        post(another + "/start", Map.of());
        version++;
        feedback.put("occurredAt", java.time.OffsetDateTime.now().toString());
        post(another + "/executions", feedback);
        token = f.vet();
        var reviewed = send("GET", path, null, 200);
        assertThat(reviewed.path("phase").asText()).isEqualTo("REVIEW");
        version = reviewed.path("rowVersion").asInt();
        post(path + "/follow-ups", ready);
        version++;
        db.update(
                "update device_session set channel='MINIAPP' where account_id=(select id from"
                        + " account where login_norm=?)",
                "admin" + suffix);
        send("POST", path + "/close", close, 403);
        db.update(
                "update device_session set channel='WEB' where account_id=(select id from account"
                        + " where login_norm=?)",
                "admin" + suffix);
        post(path + "/close", close);
        for (var action :
                Map.of(
                                incident + "/claim",
                                "admin",
                                path + "/notes",
                                "admin",
                                newer + "/supersede",
                                "admin",
                                live + "/assign",
                                "owner",
                                live + "/block",
                                "staff",
                                lastTask + "/executions",
                                "staff",
                                path + "/close",
                                "admin")
                        .entrySet()) {
            assertThat(
                            db.queryForList(
                                    "select a.login_norm from audit_event e join account a on"
                                        + " a.id=e.actor where e.farm_id=?::uuid and e.action=? and"
                                        + " e.outcome='SUCCESS'",
                                    String.class,
                                    f.farm(),
                                    "POST /api/v1" + action.getKey()))
                    .as(action.getKey())
                    .containsExactly(action.getValue() + suffix);
        }
        assertThat(
                        db.queryForList(
                                "select a.login_norm from audit_event e join account a on"
                                        + " a.id=e.actor where e.farm_id=?::uuid and e.action=? and"
                                        + " e.outcome='SUCCESS'",
                                String.class,
                                f.farm(),
                                "POST /api/v1" + live + "/executions"))
                .containsExactlyInAnyOrder("staff" + suffix, "relief" + suffix);
        token = f.worker();
        assertThat(send("GET", incident, null, 200).toString())
                .contains("visible summary")
                .doesNotContain("private details");
        token = f.vet();
        version++;
        send("POST", path + "/notes", Map.of("kind", "FACT", "body", "closed"), 409);
        post(path + "/reopen", Map.of("reason", "new evidence"));
        var reopened = send("GET", path, null, 200);
        assertThat(reopened.get("roundNo").asInt()).isEqualTo(2);
        assertThat(reopened.at("/rounds/1/conclusion").asText()).isEqualTo("private details");
    }

    @Test
    void transferredPlanTargets() throws Exception {
        var f = fieldSetup();
        var incident = claim(f);
        post(incident + "/open-case", Map.of("reason", "check"));
        var path =
                f.path()
                        + "/cases/"
                        + send("GET", f.path() + "/casebook", null, 200).at("/0/id").asText();
        version = 1;
        post(path + "/notes", Map.of("kind", "CONFIRMATION", "body", "checked"));
        token = f.owner();
        var other = post(f.path() + "/houses", Map.of("name", "other", "code", "OTHER")).asText();
        var pens = new ArrayList<String>();
        for (String code : List.of("SECOND", "THIRD", "OUTSIDE"))
            pens.add(
                    post(
                                    f.path() + "/pens",
                                    Map.of(
                                            "name",
                                            code,
                                            "code",
                                            code,
                                            "houseId",
                                            code.equals("OUTSIDE") ? other : f.house()))
                            .asText());
        var stock = f.path() + "/stock-events";
        String from = f.pen();
        int count = 12;
        for (String to : pens) {
            post(
                    stock,
                    Map.of(
                            "source",
                            Map.of("batchId", f.batch(), "penId", from, "version", 1),
                            "target",
                            Map.of("batchId", f.batch(), "penId", to, "version", 0),
                            "count",
                            count,
                            "reason",
                            "move"));
            from = to;
            count -= 4;
        }
        token = f.vet();
        var info = send("GET", path, null, 200);
        var positions = info.get("positions");
        assertThat(positions.size()).isEqualTo(3);
        assertThat(positions.toString())
                .contains(f.pen(), pens.get(0), pens.get(1))
                .doesNotContain(pens.get(2));
        var now = java.time.OffsetDateTime.now();
        var draft =
                new HashMap<String, Object>(
                        Map.of(
                                "incidentId",
                                info.at("/sources/0/id").asText(),
                                "targetPenId",
                                pens.get(2),
                                "locationVersion",
                                1,
                                "memberId",
                                f.workerId(),
                                "body",
                                "observe",
                                "feedbackRequired",
                                "review",
                                "dueAt",
                                now.plusHours(2).toString(),
                                "followUpDueAt",
                                now.plusHours(4).toString()));
        version = info.path("rowVersion").asInt();
        send("POST", path + "/plans", draft, 404);
        draft.put("targetPenId", pens.get(1));
        send("POST", path + "/plans", draft, 404);
        draft.put("locationVersion", 2);
        var plan = f.path() + "/plans/" + post(path + "/plans", draft).asText();
        version = 1;
        post(plan + "/sign", Map.of("caseVersion", 3));
        token = f.owner();
        post(
                stock,
                Map.of(
                        "source",
                        Map.of("batchId", f.batch(), "penId", f.pen(), "version", 2),
                        "count",
                        1,
                        "reason",
                        "original pen"));
        token = f.worker();
        String tasks = f.path() + "/care-tasks";
        var task = send("GET", tasks, null, 200).get(0);
        assertThat(task.path("penId").asText()).isEqualTo(pens.get(1));
        assertThat(task.path("validPosition").asBoolean()).isTrue();
        post(tasks + "/" + task.path("id").asText() + "/start", Map.of());
        token = f.owner();
        post(
                stock,
                Map.of(
                        "source",
                        Map.of("batchId", f.batch(), "penId", pens.get(1), "version", 2),
                        "count",
                        1,
                        "reason",
                        "changed target"));
        token = f.worker();
        var paused = send("GET", tasks, null, 200).get(0);
        assertThat(paused.get("status").asText()).isEqualTo("PAUSED");
        assertThat(paused.get("validPosition").asBoolean()).isFalse();
        token = f.vet();
        var updated = send("GET", path, null, 200);
        assertThat(updated.at("/plans/0/targetPen").asText()).isEqualTo("THIRD");
        assertThat(updated.at("/plans/0/locationVersion").asInt()).isEqualTo(2);
        assertThat(updated.at("/sources/0/penId").asText()).isEqualTo(f.pen());
        token = f.owner();
        version = 1;
        String grants = f.path() + "/members/" + f.vetId() + "/grants";
        send(
                "PUT",
                grants,
                Map.of(
                        "vetVerified",
                        true,
                        "bindings",
                        List.of(Map.of("role", "VET", "penId", f.pen()))),
                200);
        String work =
                f.path()
                        + "/work-items/"
                        + db.queryForObject(
                                "select id from work_item where kind='CASE' and farm_id=?::uuid",
                                UUID.class,
                                f.farm());
        assertThat(send("GET", work, null, 200).path("status").asText()).isEqualTo("UNASSIGNED");
        token = f.vet();
        send("GET", path, null, 404);
        send("GET", path + "/owner-access", null, 404);
        send("GET", work, null, 404);
        token = f.owner();
        version = 2;
        send(
                "PUT",
                grants,
                Map.of(
                        "vetVerified",
                        true,
                        "bindings",
                        List.of(Map.of("role", "VET", "houseId", f.house()))),
                200);
        token = f.vet();
        assertThat(send("GET", work, null, 200).path("status").asText()).isEqualTo("OPEN");
        send("GET", path, null, 200);
    }

    @Test
    void positionChangeFreezesExecution() throws Exception {
        var f = fieldSetup();
        var incident = claim(f);
        post(incident + "/open-case", Map.of("reason", "test"));
        var entry = send("GET", f.path() + "/casebook", null, 200).get(0);
        String path = f.path() + "/cases/" + entry.get("id").asText();
        version = 1;
        post(path + "/notes", Map.of("kind", "CONFIRMATION", "body", "confirmed"));
        var now = java.time.OffsetDateTime.now();
        version = 2;
        var draft =
                Map.of(
                        "incidentId",
                        send("GET", path, null, 200).at("/sources/0/id").asText(),
                        "locationVersion",
                        1,
                        "body",
                        "observe",
                        "feedbackRequired",
                        "record",
                        "dueAt",
                        now.plusHours(2).toString(),
                        "additionalTasks",
                        List.of(
                                Map.of(
                                        "body",
                                        "second",
                                        "feedbackRequired",
                                        "note",
                                        "dueAt",
                                        now.plusHours(3).toString())),
                        "followUpDueAt",
                        now.plusHours(5).toString());
        var plan = f.path() + "/plans/" + post(path + "/plans", draft).asText();
        version = 1;
        post(plan + "/sign", Map.of("caseVersion", 3));
        token = f.owner();
        var task = send("GET", f.path() + "/care-tasks", null, 200).get(0);
        assertThat(task.get("workStatus").asText()).isEqualTo("UNASSIGNED");
        var live = f.path() + "/care-tasks/" + task.get("id").asText();
        post(live + "/assign", Map.of("memberId", f.workerId(), "reason", "assigned"));
        post(
                f.path() + "/stock-events",
                Map.of(
                        "source",
                        Map.of("batchId", f.batch(), "penId", f.pen(), "version", 1),
                        "count",
                        2,
                        "reason",
                        "moved"));
        var paused = send("GET", f.path() + "/care-tasks", null, 200);
        assertThat(paused.size()).isEqualTo(2);
        for (var step : paused) assertThat(step.path("status").asText()).isEqualTo("PAUSED");
        token = f.worker();
        assertThat(send("GET", live, null, 200).get("status").asText()).isEqualTo("PAUSED");
        version = 3;
        send("POST", live + "/start", Map.of(), 409);
        token = f.vet();
        var frozen = send("GET", path, null, 200);
        assertThat(frozen.path("rowVersion").asInt()).isEqualTo(6);
        assertThat(frozen.at("/plans/0/rowVersion").asInt()).isEqualTo(3);
        version = 3;
        send("POST", plan + "/resume", Map.of("caseVersion", 6, "reason", "check"), 409);
    }

    @Test
    void caseSuccession() throws Exception {
        var f = fieldSetup();
        var incident = claim(f);
        post(incident + "/open-case", Map.of("reason", "check"));
        var entry = send("GET", f.path() + "/casebook", null, 200).get(0);
        String path = f.path() + "/cases/" + entry.get("id").asText();
        db.update(
                "insert into account(login_norm,password_hash,admin) select ?,password_hash,false"
                        + " from account where login_norm=?",
                "expert" + suffix,
                "staff" + suffix);
        token = f.owner();
        version = 1;
        var invite =
                post(
                        f.path() + "/invitations",
                        Map.of(
                                "targetIdentity",
                                "expert" + suffix,
                                "vetVerified",
                                true,
                                "bindings",
                                List.of(Map.of("role", "VET", "houseId", f.house()))));
        var expert = sign("expert");
        accept(invite);
        select(f.farm());
        send("GET", path, null, 404);
        token = f.vet();
        var source = send("GET", path, null, 200).at("/sources/0");
        post(path + "/notes", Map.of("kind", "CONFIRMATION", "body", "confirmed"));
        var now = java.time.OffsetDateTime.now();
        var draft =
                Map.of(
                        "incidentId",
                        source.get("id").asText(),
                        "locationVersion",
                        source.get("locationVersion").asLong(),
                        "memberId",
                        f.workerId(),
                        "body",
                        "observe",
                        "feedbackRequired",
                        "record",
                        "dueAt",
                        now.plusHours(2).toString(),
                        "followUpDueAt",
                        now.plusHours(5).toString(),
                        "reason",
                        "reviewed");
        version = 2;
        String plan = f.path() + "/plans/" + post(path + "/plans", draft).asText();
        token = f.worker();
        assertThat(send("GET", f.path() + "/work-items", null, 200).toString())
                .doesNotContain("EXECUTION");
        token = f.vet();
        version = 1;
        send("POST", plan + "/sign", Map.of("caseVersion", 2), 412);
        post(plan + "/sign", Map.of("caseVersion", 3));
        assertThat(send("GET", path + "/owner-access", null, 200).path("caseId"))
                .isEqualTo(entry.get("id"));
        var work =
                db.queryForMap(
                        "select id,row_version,due_at from work_item where kind='CASE' and"
                                + " source_id=?::uuid",
                        entry.get("id").asText());
        String item = f.path() + "/work-items/" + work.get("id");
        token = f.owner();
        assertThat(send("GET", item + "/successors", null, 200).size()).isZero();
        version = 1;
        post(f.path() + "/members/" + f.vetId() + "/suspend", Map.of("reason", "departure"));
        assertThat(send("GET", f.path() + "/work-items", null, 200).toString())
                .contains("UNASSIGNED");
        token = expert;
        send("GET", path + "/owner-access", null, 404);
        send("GET", item + "/successors", null, 403);
        token = f.owner();
        var candidates = send("GET", item + "/successors", null, 200);
        assertThat(candidates.size()).isOne();
        var cmd = Map.of("memberId", candidates.at("/0/memberId").asText(), "reason", "departure");
        version = ((Number) work.get("row_version")).intValue() + 1;
        send("POST", item + "/cancel", cmd, 404);
        key = UUID.randomUUID().toString();
        post(item + "/reassign", cmd);
        post(item + "/reassign", cmd);
        key = null;
        send("POST", item + "/reassign", cmd, 412);
        var event =
                send("GET", f.path() + "/audit-events?action=reassign&outcome=SUCCESS", null, 200)
                        .at("/items/0");
        String changes = event.path("changes").asText();
        assertThat(changes)
                .contains("case_handover", "previous_vet", "next_vet", "owner_vet_id", "signed_by")
                .doesNotContain("content", "feedback_required", "confirmed", "observe");
        var transfer = json.readTree(changes);
        var assignments = new java.util.HashSet<String>();
        for (var change : transfer)
            if (change.path("entity").asText().equals("clinical_case")) {
                assignments.add(change.at("/before/owner_vet_id").asText());
                assignments.add(change.at("/after/owner_vet_id").asText());
            }
        assertThat(assignments).hasSize(2).doesNotContain("");
        assertThat(send("GET", f.path() + "/audit-events?action=notes", null, 200).toString())
                .contains("author_id")
                .doesNotContain("confirmed");
        assertThat(
                        db.queryForMap("select due_at from work_item where id=?", work.get("id"))
                                .get("due_at"))
                .isEqualTo(work.get("due_at"));
        send("GET", path, null, 404);
        token = expert;
        send("GET", path + "/owner-access", null, 200);
        var detail = send("GET", path, null, 200);
        assertThat(detail.at("/plans/0/status").asText()).isEqualTo("PAUSED");
        assertThat(detail.at("/notes/0/currentConfirmation").asBoolean(true)).isFalse();
        assertThat(send("GET", f.path() + "/notifications", null, 200).toString())
                .contains("REASSIGNED");
        version = detail.get("rowVersion").asInt();
        send("POST", path + "/plans", draft, 404);
        post(path + "/notes", Map.of("kind", "CONFIRMATION", "body", "independent"));
        version++;
        post(path + "/plans", draft);
    }

    @Test
    void consultationScope() throws Exception {
        var f = fieldSetup();
        var incident = claim(f);
        post(incident + "/open-case", Map.of("reason", "check"));
        var entry = send("GET", f.path() + "/casebook", null, 200).get(0);
        String path = f.path() + "/cases/" + entry.get("id").asText();
        db.update(
                "insert into account(login_norm,password_hash,admin) select ?,password_hash,false"
                        + " from account where login_norm=?",
                "expert" + suffix,
                "staff" + suffix);
        token = f.owner();
        version = 1;
        String extra =
                post(f.path() + "/houses", Map.of("code", "EXTRA", "name", "extra")).asText();
        post(f.path() + "/pens", Map.of("code", "EXTRA", "name", "extra", "houseId", extra));
        var invite =
                post(
                        f.path() + "/invitations",
                        Map.of(
                                "targetIdentity",
                                "expert" + suffix,
                                "vetVerified",
                                true,
                                "bindings",
                                List.of(
                                        Map.of("role", "VET", "houseId", f.house()),
                                        Map.of("role", "VET", "houseId", extra))));
        var expert = sign("expert");
        accept(invite);
        select(f.farm());
        send("GET", path, null, 404);
        token = f.vet();
        var people = send("GET", path, null, 200).get("people");
        for (var person : people)
            if (person.get("role").asText().equals("VET")) {
                var q =
                        post(
                                path + "/consultations",
                                Map.of(
                                        "memberId",
                                        person.get("memberId").asText(),
                                        "body",
                                        "verify",
                                        "expiresAt",
                                        java.time.OffsetDateTime.now().plusHours(1).toString()));
                assertThat(
                                db.queryForObject(
                                        "select count(*) from consultation_grant where"
                                                + " consultation_id=?::uuid",
                                        Integer.class,
                                        q.asText()))
                        .isEqualTo(2);
                assertThat(
                                db.update(
                                        "update role_grant set revoked_at=clock_timestamp() where"
                                                + " house_id=?::uuid and membership_id=?::uuid",
                                        extra,
                                        person.get("memberId").asText()))
                        .isOne();
                token = expert;
                version = 2;
                assertThat(send("GET", f.path() + "/work-items", null, 200).toString())
                        .contains("CONSULT");
                send("POST", path + "/plans", Map.of(), 403);
                send("POST", path + "/notes", Map.of("kind", "CONFIRMATION", "body", "no"), 403);
                send("POST", path + "/notes", Map.of("kind", "OPINION", "body", "advice"), 404);
                post(
                        path + "/notes",
                        Map.of("kind", "OPINION", "body", "advice", "consultationId", q.asText()));
                token = f.vet();
                version = 3;
                post(path + "/revoke", Map.of("consultationId", q.asText()));
                token = expert;
                send("GET", path, null, 404);
                return;
            }
        throw new AssertionError("no colleague");
    }

    record Field(
            String farm,
            String owner,
            String worker,
            String vet,
            String house,
            String pen,
            String batch,
            String workerId,
            String vetId) {
        String path() {
            return "/farms/" + farm;
        }

        Map<String, Object> report() {
            return new HashMap<>(
                    Map.of(
                            "clientEventId",
                            UUID.randomUUID(),
                            "batchId",
                            batch,
                            "houseId",
                            house,
                            "penId",
                            pen,
                            "occurredAt",
                            java.time.OffsetDateTime.now().toString(),
                            "description",
                            "test",
                            "priority",
                            "HIGH",
                            "countUnknown",
                            true));
        }
    }

    Field fieldSetup() throws Exception {
        setup();
        sign("admin");
        var invite = register("F");
        String owner = sign("owner");
        accept(invite);
        String farm = invite.get("id").asText(), path = "/farms/" + farm;
        select(farm);
        String house = post(path + "/houses", Map.of("code", "H", "name", "house")).asText();
        String pen =
                post(path + "/pens", Map.of("code", "P", "name", "pen", "houseId", house)).asText();
        String batch = post(path + "/batches", Map.of("code", "B")).asText();
        post(
                path + "/stock-events",
                Map.of(
                        "target",
                        Map.of("batchId", batch, "penId", pen, "version", 0),
                        "count",
                        20,
                        "reason",
                        "in"));
        var tokens = new HashMap<String, String>();
        for (String name : List.of("staff", "admin")) {
            var personal =
                    post(
                            path + "/invitations",
                            Map.of(
                                    "targetIdentity",
                                    name + suffix,
                                    "vetVerified",
                                    name.equals("admin"),
                                    "bindings",
                                    List.of(
                                            Map.of(
                                                    "role",
                                                    name.equals("staff") ? "WORKER" : "VET",
                                                    "houseId",
                                                    house))));
            tokens.put(name, sign(name));
            accept(personal);
            select(farm);
            token = owner;
        }
        var people = send("GET", path + "/duty-candidates", null, 200);
        return new Field(
                farm,
                owner,
                tokens.get("staff"),
                tokens.get("admin"),
                house,
                pen,
                batch,
                people.get(1).get("memberId").asText(),
                people.get(0).get("memberId").asText());
    }

    @Test
    @EnabledIfEnvironmentVariable(named = "PIGHEALTH_INGEST_TEST", matches = "true")
    void reportExports() throws Exception {
        var f = fieldSetup();
        var url = f.path() + "/exports";
        var trend = f.path() + "/reports/trends";
        token = f.worker();
        send("GET", trend, null, 403);
        send("POST", f.path() + "/incidents", f.report(), 201);
        token = f.owner();
        var board = send("GET", trend + "?houseId=" + f.house(), null, 200);
        assertThat(board.path("items").size()).isEqualTo(7);
        assertThat(board.at("/items/6/received").asInt()).isOne();
        var params =
                Map.of(
                        "trends",
                        Map.of(
                                "houseId",
                                f.house(),
                                "from",
                                board.path("to").asText(),
                                "to",
                                board.path("to").asText()));
        send("POST", url, params, 403);
        var admin = sign("admin");
        String permissions = "/platform/report-permissions";
        String grant = null;
        for (var row : send("GET", permissions, null, 200))
            if (row.path("login").asText().equals("owner" + suffix))
                grant = row.get("grantId").asText();
        assertThat(grant).isNotNull();
        String permission =
                post(permissions, Map.of("grantId", grant, "enable", true, "reason", "qa"))
                        .asText();
        String audit =
                "/platform/exports/"
                        + post(
                                        "/platform/exports",
                                        Map.of("audit", Map.of("actor", "admin" + suffix)))
                                .asText();
        post(audit + "/generate", Map.of());
        assertThat(reportCsv(audit))
                .contains("UTC", "SUCCESS")
                .doesNotContain(suffix, "qa", "/api/");
        token = f.owner();
        epoch = 2;
        db.update(
                "update report_export set expires_at=clock_timestamp() where id=?::uuid",
                audit.substring(audit.lastIndexOf('/') + 1));
        token = admin;
        epoch = 1;
        send("GET", audit + "/content", null, 404);
        token = f.owner();
        epoch = 2;
        String first = url + "/" + post(url, params).asText();
        String second = url + "/" + post(url, params).asText();
        post(first + "/generate", Map.of());
        var csv = reportCsv(first);
        var object =
                db.queryForObject(
                        "select id from export_object where export_id=?::uuid and published",
                        UUID.class,
                        first.substring(first.lastIndexOf('/') + 1));
        byte[] original = csv.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        var altered = original.clone();
        altered[0] ^= 1;
        try {
            for (var broken :
                    List.of(
                            altered,
                            Arrays.copyOf(original, original.length - 1),
                            Arrays.copyOf(original, original.length + 1))) {
                com.linyi.pighealth.farm.ExportFixture.replace(reportFiles, object, broken);
                assertThat(send("GET", first + "/content", null, 409).path("code").asText())
                        .isEqualTo("DIGEST_MISMATCH");
            }
        } finally {
            com.linyi.pighealth.farm.ExportFixture.replace(reportFiles, object, original);
        }
        assertThat(reportCsv(first)).isEqualTo(csv);
        assertThat(csv)
                .contains(board.path("to").asText() + ",0,0,1,0,,,0,0")
                .doesNotContain("test", suffix, f.house());
        token = admin;
        epoch = 1;
        post(
                permissions,
                Map.of(
                        "grantId",
                        grant,
                        "permissionId",
                        permission,
                        "enable",
                        false,
                        "reason",
                        "qa revoke"));
        token = f.owner();
        epoch = 2;
        send("GET", first + "/content", null, 403);
        send("POST", second + "/generate", Map.of(), 403);
        token = admin;
        epoch = 1;
        post(permissions, Map.of("grantId", grant, "enable", true, "reason", "new"));
        token = f.owner();
        epoch = 2;
        send("GET", first + "/content", null, 404);
        assertThat(
                        send("GET", f.path() + "/audit-events?action=EXPORT_CANCELLED", null, 200)
                                .path("items")
                                .size())
                .isEqualTo(2);
        var frozen = post(url, params).asText();
        db.update("update farm set status='FROZEN' where id=?::uuid", f.farm());
        send("GET", url, null, 404);
        db.update("update farm set status='ACTIVE' where id=?::uuid", f.farm());
        send("POST", url + "/" + frozen + "/generate", Map.of(), 404);
        String grantForTest = grant;
        String concurrent = url + "/" + post(url, params).asText();
        post(concurrent + "/generate", Map.of());
        org.mockito.Mockito.doAnswer(
                        invocation -> {
                            var result = invocation.callRealMethod();
                            db.update(
                                    "update report_permission set revoked_at=clock_timestamp()"
                                            + " where grant_id=?::uuid and revoked_at is null",
                                    grantForTest);
                            return result;
                        })
                .when(reportFiles)
                .read(
                        org.mockito.ArgumentMatchers.any(UUID.class),
                        org.mockito.ArgumentMatchers.anyInt(),
                        org.mockito.ArgumentMatchers.anyString());
        send("GET", concurrent + "/content", null, 403);
        reportFiles.cleanup();
        assertThat(
                        db.queryForObject(
                                "select count(*) from export_object where export_id=?::uuid",
                                Integer.class,
                                concurrent.substring(concurrent.lastIndexOf('/') + 1)))
                .isZero();
        assertThat(
                        db.queryForObject(
                                "select cleaned_at is not null and filters='{}'::jsonb from"
                                        + " report_export where id=?::uuid",
                                Boolean.class,
                                frozen))
                .isTrue();
    }

    @org.springframework.test.context.bean.override.mockito.MockitoSpyBean
    com.linyi.pighealth.farm.service.ReportFiles reportFiles;

    String reportCsv(String path) throws Exception {
        var res =
                mvc.perform(
                                request(HttpMethod.GET, "/api/v1" + path + "/content")
                                        .header("Authorization", "Bearer " + token)
                                        .header("X-Context-Version", epoch))
                        .andReturn()
                        .getResponse();
        assertThat(res.getStatus()).isEqualTo(200);
        return new String(res.getContentAsByteArray(), java.nio.charset.StandardCharsets.UTF_8);
    }

    @Test
    void freezeCancelsDispatchOnlyForAffectedFarm() throws Exception {
        var f = fieldSetup();
        token = f.worker();
        var sub = post("/me/reminders", Map.of()).asText();
        token = f.owner();
        post(
                f.path() + "/work-items",
                Map.of(
                        "memberId",
                        f.workerId(),
                        "penId",
                        f.pen(),
                        "role",
                        "WORKER",
                        "priority",
                        "URGENT",
                        "title",
                        "check",
                        "dueAt",
                        java.time.OffsetDateTime.now().plusHours(1).toString()));
        var conv = f.path() + "/conversations";
        var thread =
                post(conv, Map.of("title", "reports", "windowDays", 7, "houseId", f.house()))
                        .asText();
        var asks = conv + "/" + thread + "/answers";
        var run = send("POST", asks, Map.of("question", "reports"), 202);
        var admin = sign("admin");
        var other = register("Other");
        var b = other.get("id").asText();
        token = f.owner();
        epoch = 2;
        accept(other);
        token = admin;
        epoch = 1;
        version = 2;
        post("/platform" + f.path() + "/freeze", Map.of("reason", "pause"));
        token = f.owner();
        epoch = 2;
        send("GET", f.path() + "/directory", null, 404);
        send("POST", asks, Map.of("question", "blocked"), 404);
        select(b);
        send("GET", "/farms/" + b + "/directory", null, 200);
        token = admin;
        epoch = 1;
        version = 3;
        post("/platform" + f.path() + "/restore", Map.of("reason", "resume"));
        token = f.owner();
        epoch = 3;
        select(f.farm());
        send("GET", f.path() + "/directory", null, 200);
        assertThat(
                        db.queryForObject(
                                "select status from answer_run where message_id=?::uuid",
                                String.class,
                                run.get("messageId").asText()))
                .isEqualTo("CANCELLED");
        assertThat(
                        db.queryForList(
                                "select state from reminder_delivery where subscription_id=?::uuid",
                                String.class,
                                sub))
                .containsOnly("CANCELLED");
        send("POST", asks, Map.of("question", "fresh"), 202);
    }

    @Test
    void externalReminders() throws Exception {
        var f = fieldSetup();
        String api = "/me/reminders";
        token = f.worker();
        assertThat(send("GET", api, null, 200).has("subscriptionId")).isFalse();
        String sub = post(api, Map.of()).asText();
        token = f.owner();
        send("POST", api + "/" + sub + "/stop", Map.of(), 404);
        var input =
                Map.of(
                        "memberId",
                        f.workerId(),
                        "penId",
                        f.pen(),
                        "role",
                        "WORKER",
                        "priority",
                        "URGENT",
                        "title",
                        "private details",
                        "dueAt",
                        java.time.OffsetDateTime.now().plusHours(1).toString());
        String jobs = f.path() + "/work-items";
        post(jobs, input);
        reminderCode = 503;
        reminderKeys.clear();
        reminderBodies.clear();
        for (int i = 0; i < 3; i++) {
            db.update(
                    "update reminder_delivery set next_at=now() where subscription_id=?::uuid",
                    sub);
            assertThat(reminderWorker.deliver()).isTrue();
        }
        assertThat(reminderKeys).hasSize(3).containsOnly(reminderKeys.getFirst());
        var payload = json.readTree(reminderBodies.getFirst());
        assertThat(payload.size()).isEqualTo(2);
        assertThat(payload.path("template").asText()).isEqualTo("INBOX_PENDING");
        assertThat(payload.path("recipient").asText())
                .isEqualTo(
                        db.queryForObject(
                                "select account_id::text from reminder_subscription where"
                                        + " id=?::uuid",
                                String.class,
                                sub));
        String retry = api + "/deliveries/" + reminderKeys.getFirst() + "/retry";
        send("POST", retry, Map.of(), 404);
        token = f.worker();
        assertThat(send("GET", api, null, 200).at("/items/0/state").asText()).isEqualTo("FAILED");
        post(retry, Map.of());
        reminderCode = 202;
        assertThat(reminderWorker.deliver()).isTrue();
        assertThat(send("GET", api, null, 200).at("/items/0/state").asText()).isEqualTo("SENT");
        token = f.owner();
        var id = post(jobs, input).asText();
        post(jobs + "/" + id + "/cancel", Map.of("reason", "cancel"));
        var read = post(jobs, input).asText();
        var note =
                db.queryForObject(
                        "select n.id from notification n join reminder_delivery d on"
                                + " n.id=d.notification_id where n.work_id=?::uuid and"
                                + " d.subscription_id=?::uuid",
                        UUID.class,
                        read,
                        sub);
        token = f.worker();
        send("PUT", f.path() + "/notifications/" + note + "/read", null, 200);
        token = f.owner();
        for (int i = 0; i < 5 && reminderWorker.deliver(); i++) {}
        assertThat(
                        db.queryForObject(
                                "select state from reminder_delivery where notification_id=?",
                                String.class,
                                note))
                .isEqualTo("CANCELLED");
        post(jobs, input);
        db.update("update membership set status='SUSPENDED' where id=?::uuid", f.workerId());
        assertThat(reminderWorker.deliver()).isTrue();
        db.update("update membership set status='ACTIVE' where id=?::uuid", f.workerId());
        assertThat(reminderBodies).hasSize(4);
        post(jobs, input);
        token = f.worker();
        db.update(
                "update reminder_delivery set state='SENDING',lease_until=now()-interval '1"
                        + " minute',attempt=1 where subscription_id=?::uuid and state='WAITING'",
                sub);
        reminderCode = 400;
        assertThat(reminderWorker.deliver()).isTrue();
        assertThat(send("GET", api, null, 200).at("/items/0/attempt").asInt()).isEqualTo(2);
        String delivery = reminderKeys.getLast();
        String lookup = "/platform/failures?kind=REMINDER&id=" + delivery;
        String retryAsAdmin = "/platform/failures/" + delivery + "/retry";
        send("GET", lookup, null, 403);
        send("POST", retryAsAdmin, Map.of(), 403);
        var admin = sign("admin");
        var failure = send("GET", lookup, null, 200).at("/items/0");
        assertThat(failure.path("errorCode").asText()).isEqualTo("REJECTED");
        assertThat(failure.path("failedAt").asText()).isNotBlank();
        assertThat(failure.toString())
                .doesNotContain("private details", sub, f.farm(), suffix, "recipient", "account");
        post(retryAsAdmin, Map.of());
        assertThat(send("GET", lookup, null, 200).path("items").size()).isZero();
        token = f.owner();
        epoch = 2;
        post(jobs, input);
        token = f.worker();
        post(api + "/" + sub + "/stop", Map.of());
        assertThat(reminderWorker.deliver()).isFalse();
        assertThat(reminderBodies).hasSize(5);
        token = admin;
        epoch = 1;
        send("POST", retryAsAdmin, Map.of(), 404);
        assertThat(
                        db.queryForObject(
                                "select count(*) from reminder_delivery where"
                                        + " subscription_id=?::uuid and state in"
                                        + " ('FAILED','WAITING','SENDING')",
                                Integer.class,
                                sub))
                .isZero();
    }

    @Autowired com.linyi.pighealth.system.worker.ReminderWorker reminderWorker;
    static volatile int reminderCode = 503;
    static final List<String> reminderKeys = new java.util.concurrent.CopyOnWriteArrayList<>();
    static final List<String> reminderBodies = new java.util.concurrent.CopyOnWriteArrayList<>();

    @Test
    void inspectionAndIncidentsShareOneSubmission() throws Exception {
        exerciseInspectionSubmission(false);
    }

    @Test
    void inspectionReceiptScope() throws Exception {
        exerciseInspectionSubmission(true);
    }

    private void exerciseInspectionSubmission(boolean multi) throws Exception {
        var f = fieldSetup();
        String path = f.path();
        String plan =
                post(
                                path + "/inspection-plans",
                                Map.of(
                                        "name",
                                        "daily",
                                        "cadenceDays",
                                        1,
                                        "deadlineMinutes",
                                        30,
                                        "memberId",
                                        f.workerId(),
                                        "batchId",
                                        f.batch(),
                                        "penId",
                                        f.pen(),
                                        "checklist",
                                        List.of("check")))
                        .asText();
        dispatch.tick();
        dispatch.tick();
        post(path + "/inspection-plans/" + plan + "/pause", Map.of("reason", "pause"));
        var tasks = send("GET", path + "/inspection-tasks", null, 200);
        assertThat(tasks.size()).isOne();
        String task = path + "/inspection-tasks/" + tasks.get(0).get("id").asText();
        token = f.vet();
        send("POST", task + "/start", Map.of(), 404);
        token = f.worker();
        post(task + "/start", Map.of());
        version = 2;
        var body = new HashMap<String, Object>();
        body.put("clientEventId", UUID.randomUUID());
        body.put("observedAt", java.time.OffsetDateTime.now().toString());
        body.put("observedCount", 10);
        body.put("answers", List.of("ABNORMAL"));
        body.put("outcome", "ABNORMAL");
        send("POST", task + "/submit", body, 422);
        body.put("incidents", multi ? List.of(f.report(), f.report()) : List.of(f.report()));
        var result = post(task + "/submit", body);
        assertThat(post(task + "/submit", body)).isEqualTo(result);
        assertThat(result.get("incidentIds").size()).isEqualTo(multi ? 2 : 1);
        var receipt = path + "/submissions/" + body.get("clientEventId");
        assertThat(result.path("submissionKind").asText()).isEqualTo("INSPECTION");
        assertThat(result.path("taskId")).isEqualTo(tasks.at("/0/id"));
        assertThat(send("GET", receipt, null, 200)).isEqualTo(result);
        if (multi) {
            assertThat(result.at("/incidentIds/0")).isNotEqualTo(result.at("/incidentIds/1"));
            var report = f.report();
            var incident = send("POST", path + "/incidents", report, 201);
            var own = path + "/submissions/" + report.get("clientEventId");
            var found = send("GET", own, null, 200);
            assertThat(found.size()).isEqualTo(3);
            for (var key : List.of("clientEventId", "submissionKind", "id"))
                assertThat(found.get(key)).isEqualTo(incident.get(key));
            token = f.owner();
            send("GET", receipt, null, 404);
            send("GET", own, null, 404);
            token = f.worker();
            db.update("update pen set enabled=false where id=?::uuid", f.pen());
            send("GET", receipt, null, 403);
            send("GET", own, null, 403);
            return;
        }
        var empty = send("GET", path + "/dashboard", null, 200);
        assertThat(empty.at("/inspections/total").asInt()).isZero();
        assertThat(empty.at("/acceptance/median").isNull()).isTrue();
        assertThat(empty.at("/incidents/total").asInt()).isOne();
        assertThat(send("GET", path + "/reports/incidents", null, 200).at("/items/0/id").asText())
                .isEqualTo(result.at("/incidentIds/0").asText());
        send("GET", path + "/dashboard?houseId=" + UUID.randomUUID(), null, 404);
        send("GET", path + "/dashboard?from=2025-01-02&to=2025-01-01", null, 422);
        db.update(
                "update work_item set due_at=closed_at where kind='INSPECTION' and"
                        + " source_id=?::uuid",
                tasks.get(0).get("id").asText());
        assertThat(
                        send("GET", path + "/dashboard?houseId=" + f.house(), null, 200)
                                .at("/inspections/timely")
                                .asInt())
                .isOne();
        assertThat(
                        send("GET", path + "/reports/inspections", null, 200)
                                .at("/items/0/timely")
                                .asBoolean())
                .isTrue();
        token = f.vet();
        assertThat(send("GET", path + "/reports/inspections", null, 200).get("total").asInt())
                .isZero();
        token = f.worker();
        var record = result.get("id").asText();
        var incident = result.at("/incidentIds/0").asText();
        version = 1;
        send("POST", path + "/incidents/" + incident + "/withdraw", Map.of("reason", "linked"), 409);
        assertThat(send("GET", path + "/incidents/" + incident, null, 200).get("status").asText())
                .isEqualTo("UNASSIGNED");
        version = 1;
        post(
                path + "/inspection-records/" + record + "/corrections",
                Map.of("reason", "note", "changes", "extra"));
        assertThat(send("GET", path + "/inspection-records", null, 200).toString())
                .contains("extra", "ABNORMAL");
        assertThat(
                        send("GET", path + "/inspection-records", null, 200)
                                .get(0)
                                .hasNonNull("stockEventId"))
                .isFalse();
        token = f.owner();
        var managerRecord = send("GET", path + "/inspection-records", null, 200).get(0);
        assertThat(managerRecord.path("stock").asInt()).isEqualTo(20);
        assertThat(managerRecord.path("stockEventId").asText())
                .isEqualTo(send("GET", path + "/stock-events", null, 200).at("/0/id").asText());
        assertThat(
                        send("GET", path + "/incidents/" + incident, null, 200)
                                .get("description")
                                .isNull())
                .isTrue();
        post(
                path + "/incidents/" + incident + "/assign",
                Map.of("memberId", f.vetId(), "reason", "cover"));
        token = f.vet();
        assertThat(
                        send("GET", path + "/incidents/" + incident, null, 200)
                                .get("description")
                                .asText())
                .isEqualTo("test");
    }

    @Test
    void temporaryReportsRouteToActiveShiftAndRespectCounts() throws Exception {
        var f = fieldSetup();
        String path = f.path();
        var now = java.time.OffsetDateTime.now();
        post(
                path + "/vet-shifts",
                Map.of(
                        "memberId",
                        f.vetId(),
                        "startsAt",
                        now.minusHours(1).toString(),
                        "endsAt",
                        now.plusHours(1).toString()));
        token = f.worker();
        var report = f.report();
        report.put("affectedCount", 0);
        send("POST", path + "/incidents", report, 422);
        report.put("countUnknown", false);
        report.put("affectedCount", 21);
        send("POST", path + "/incidents", report, 422);
        report.put("discrepancy", "check");
        var item = send("POST", path + "/incidents", report, 201);
        assertThat(item.get("status").asText()).isEqualTo("WAITING");
        String id = item.get("id").asText();
        assertThat(send("POST", path + "/incidents", report, 201).get("id").asText()).isEqualTo(id);
        report.put("description", "changed");
        send("POST", path + "/incidents", report, 409);
        post(path + "/incidents/" + id + "/supplements", Map.of("description", "further"));
        token = f.vet();
        assertThat(send("GET", path + "/work-items", null, 200).toString()).contains(id);
        assertThat(send("GET", path + "/incidents/" + id, null, 200).toString())
                .contains("further");
        token = f.owner();
        assertThat(send("GET", path + "/notifications", null, 200).toString())
                .contains("URGENT", id);
    }

    @Autowired com.linyi.pighealth.system.service.InboxClock clock;

    @Test
    void personalInboxAndHistory() throws Exception {
        setup();
        String admin = sign("admin");
        var invitation = register("I");
        String owner = sign("owner");
        var notices = send("GET", "/me/notifications?status=UNREAD", null, 200);
        assertThat(notices.get("items").size()).isOne();
        assertThat(notices.toString()).doesNotContain(invitation.get("challenge").asText());
        var notice = notices.at("/items/0/id").asText();
        for (int i = 0; i < 2; i++) send("PUT", "/me/notifications/" + notice + "/read", null, 200);
        assertThat(send("GET", "/me/inbox-counts", null, 200).get("pending").asInt()).isOne();
        assertThat(send("GET", "/me/inbox-counts", null, 200).get("unread").asInt()).isZero();
        token = admin;
        send("PUT", "/me/notifications/" + notice + "/read", null, 404);
        var events =
                send("GET", "/platform/audit-events?actor=admin" + suffix + "&limit=1", null, 200);
        assertThat(events.get("hasMore").asBoolean()).isTrue();
        assertThat(events.toString()).doesNotContain("token_digest", "password_hash", password);
        var next =
                send(
                        "GET",
                        "/platform/audit-events?actor=admin"
                                + suffix
                                + "&cursor="
                                + events.get("nextCursor").asText(),
                        null,
                        200);
        assertThat(next.at("/items/0/id")).isNotEqualTo(events.at("/items/0/id"));
        token = owner;
        accept(invitation);
        assertThat(send("GET", "/me/notifications/" + notice, null, 200).get("status").asText())
                .isEqualTo("DONE");
        select(invitation.get("id").asText());
        var audit =
                send(
                        "GET",
                        "/farms/" + invitation.get("id").asText() + "/audit-events?action=ACCEPT",
                        null,
                        200);
        assertThat(audit.toString())
                .contains("membership", "PENDING", "ACCEPTED")
                .doesNotContain("challenge_digest");
    }

    @Test
    void reassignPreservesDeadlineAndOldOwnerLosesAccess() throws Exception {
        setup();
        String admin = sign("admin");
        var invitation = register("W");
        String owner = sign("owner");
        accept(invitation);
        String farm = invitation.get("id").asText(), path = "/farms/" + farm;
        select(farm);
        var house = post(path + "/houses", Map.of("code", "H", "name", "House")).asText();
        var pen =
                post(path + "/pens", Map.of("code", "P", "name", "Pen", "houseId", house)).asText();
        for (String target : List.of("staff", "admin")) {
            var invite =
                    post(
                            path + "/invitations",
                            Map.of(
                                    "targetIdentity",
                                    target + suffix,
                                    "bindings",
                                    List.of(Map.of("role", "WORKER", "penId", pen))));
            token = sign(target);
            accept(invite);
            select(farm);
            token = owner;
        }
        var candidates = send("GET", path + "/duty-candidates", null, 200);
        String staff = candidates.get(1).get("memberId").asText();
        String other = candidates.get(0).get("memberId").asText();
        var input =
                Map.of(
                        "memberId",
                        staff,
                        "penId",
                        pen,
                        "role",
                        "WORKER",
                        "priority",
                        "URGENT",
                        "title",
                        "test",
                        "dueAt",
                        java.time.OffsetDateTime.now().plusHours(1).toString());
        key = UUID.randomUUID().toString();
        String id = post(path + "/work-items", input).asText();
        assertThat(post(path + "/work-items", input).asText()).isEqualTo(id);
        key = null;
        String item = path + "/work-items/" + id;
        var deadline = send("GET", item, null, 200).get("dueAt");
        send("POST", item + "/complete", Map.of("reason", "other"), 403);
        String worker = sign("staff");
        select(farm);
        var old = send("GET", path + "/notifications", null, 200);
        assertThat(old.get("items").size()).isOne();
        send("GET", path + "/audit-events", null, 403);
        token = owner;
        post(item + "/reassign", Map.of("memberId", other, "reason", "shift"));
        token = worker;
        send("GET", item, null, 404);
        send("GET", path + "/notifications/" + old.at("/items/0/id").asText(), null, 404);
        send("POST", item + "/complete", Map.of("reason", "late"), 404);
        sign("admin");
        select(farm);
        assertThat(send("GET", item, null, 200).get("dueAt")).isEqualTo(deadline);
        db.update(
                "update work_item set due_at=now()-interval '1 hour' where id=?",
                UUID.fromString(id));
        clock.tick();
        clock.tick();
        assertThat(
                        db.queryForObject(
                                "select count(*) from notification where work_id=? and"
                                        + " event='OVERDUE'",
                                Integer.class,
                                UUID.fromString(id)))
                .isEqualTo(2);
        send("POST", item + "/complete", Map.of("reason", "done"), 412);
        version = 2;
        post(item + "/complete", Map.of("reason", "done"));
        assertThat(send("GET", item, null, 200).get("status").asText()).isEqualTo("DONE");
        token = owner;
        version = 1;
        var second = post(path + "/work-items", input).asText();
        post(path + "/members/" + staff + "/suspend", Map.of("reason", "test"));
        var pending = send("GET", path + "/work-items/" + second, null, 200);
        assertThat(pending.get("status").asText()).isEqualTo("UNASSIGNED");
        assertThat(pending.get("login").isNull()).isTrue();
        var page = send("GET", path + "/work-items?limit=1", null, 200);
        assertThat(page.get("hasMore").asBoolean()).isTrue();
        var following =
                send(
                        "GET",
                        path + "/work-items?cursor=" + page.get("nextCursor").asText(),
                        null,
                        200);
        assertThat(following.at("/items/0/id")).isNotEqualTo(page.at("/items/0/id"));
        version = 2;
        post(path + "/work-items/" + second + "/cancel", Map.of("reason", "token hidden"));
        assertThat(
                        db.queryForObject(
                                "select reason from audit_event where subject=? and action like"
                                        + " '%/cancel'",
                                String.class, UUID.fromString(second)))
                .isEqualTo("[已隐藏]");
        token = worker;
        send("GET", path + "/work-items/" + second, null, 404);
    }

    @Test
    void platformGrantRevokesExistingSessionsAndCannotRevokeSelf() throws Exception {
        setup();
        String old = sign("staff");
        String admin = sign("admin");
        UUID target =
                db.queryForObject(
                        "select id from account where login_norm=?", UUID.class, "staff" + suffix);
        var grant =
                post("/platform/admin-grants", Map.of("targetAccountId", target, "reason", "test"))
                        .asText();
        token = old;
        send("GET", "/me", null, 401);
        var promoted = sign("staff");
        send("GET", "/platform/accounts", null, 200);
        String path = "/platform/admin-grants/" + grant + "/revoke";
        String state = "select a.admin and g.revoked_at is null from account a "
                + "join admin_grant g on a.id=g.account_id where a.id=? and g.id=?";
        assertThat(db.queryForObject(state, Boolean.class, target, UUID.fromString(grant))).isTrue();
        version = 2;
        send("POST", path, Map.of("reason", "test"), 403);
        token = admin;
        version = 1;
        send("POST", path, Map.of("reason", "test"), 412);
        assertThat(db.queryForObject(state, Boolean.class, target, UUID.fromString(grant))).isTrue();
        version = 2;
        post(path, Map.of("reason", "test"));
        assertThat(db.queryForObject(state.replace("a.admin and g.revoked_at is null",
                "not a.admin and g.revoked_at is not null"), Boolean.class, target, UUID.fromString(grant))).isTrue();
        token = promoted;
        send("GET", "/platform/accounts", null, 401);
    }

    @Test
    void professionalScopeDoesNotExpandWithManagement() throws Exception {
        var f = fieldSetup();
        for (String name : List.of("approver", "lead", "second")) {
            db.update(
                    "insert into account(login_norm,password_hash,admin) select ?,password_hash,?"
                            + " from account where login_norm=?",
                    name + suffix,
                    name.equals("approver"),
                    "staff" + suffix);
        }
        String platform = sign("approver");
        var inviteB =
                post(
                        "/platform/farms",
                        Map.of(
                                "code",
                                "B" + suffix,
                                "name",
                                "B",
                                "timezone",
                                "Asia/Shanghai",
                                "targetIdentity",
                                "second" + suffix));
        String farmB = inviteB.get("id").asText(), baseB = "/farms/" + farmB;
        sign("second");
        accept(inviteB);
        select(farmB);
        String hb = post(baseB + "/houses", Map.of("code", "H", "name", "other farm")).asText();
        post(baseB + "/pens", Map.of("houseId", hb, "code", "P", "name", "other pen"));
        var otherGrant =
                post(
                        baseB + "/invitations",
                        Map.of(
                                "targetIdentity",
                                "owner" + suffix,
                                "vetVerified",
                                true,
                                "bindings",
                                List.of(Map.of("role", "VET", "houseId", hb))));
        token = f.owner();
        accept(otherGrant);
        String path = f.path();
        String h2 = post(path + "/houses", Map.of("code", "H2", "name", "second")).asText();
        String p2 =
                post(path + "/pens", Map.of("code", "P2", "name", "second", "houseId", h2))
                        .asText();
        post(
                path + "/stock-events",
                Map.of(
                        "target",
                        Map.of("batchId", f.batch(), "penId", p2, "version", 0),
                        "count",
                        4,
                        "reason",
                        "in"));
        var invite =
                post(
                        path + "/invitations",
                        Map.of(
                                "targetIdentity",
                                "lead" + suffix,
                                "vetVerified",
                                true,
                                "bindings",
                                List.of(Map.of("role", "VET", "houseId", h2))));
        String lead = sign("lead");
        accept(invite);
        select(f.farm());
        var leadId =
                db.queryForObject(
                        "select member_id from duty_candidate where farm_id=?::uuid and"
                                + " pen_id=?::uuid and role='VET'",
                        UUID.class,
                        f.farm(),
                        p2);
        var incident = claim(f);
        post(incident + "/open-case", Map.of("reason", "check"));
        String first =
                path + "/cases/" + send("GET", path + "/casebook", null, 200).at("/0/id").asText();
        String plan = prepareScopedPlan(path, first);
        token = f.owner();
        assertNoProfessionalAccess(incident, first, plan);
        select(farmB);
        assertThat(send("GET", baseB + "/directory", null, 200).toString()).contains(hb);
        send("POST", plan + "/sign", Map.of("caseVersion", 3), 404);
        select(f.farm());
        var transfer =
                post(
                                path + "/handovers",
                                Map.of("targetIdentity", "lead" + suffix, "reason", "shift"))
                        .asText();
        token = lead;
        epoch = 2;
        post("/me/handovers/" + transfer + "/accept", Map.of());
        token = platform;
        epoch = 1;
        version = 2;
        post("/platform/handovers/" + transfer + "/confirm", Map.of());
        token = lead;
        epoch = 2;
        assertThat(send("GET", path + "/dashboard", null, 200).get("houses").size()).isEqualTo(2);
        assertNoProfessionalAccess(incident, first, plan);
        var report = f.report();
        report.put("houseId", h2);
        report.put("penId", p2);
        String local =
                path
                        + "/incidents/"
                        + send("POST", path + "/incidents", report, 201).get("id").asText();
        send("POST", local + "/assign", Map.of("memberId", f.vetId(), "reason", "outside"), 404);
        post(local + "/assign", Map.of("memberId", leadId, "reason", "local"));
        version = 2;
        post(local + "/claim", Map.of());
        version = 3;
        post(local + "/open-case", Map.of("reason", "local"));
        var book = send("GET", path + "/casebook", null, 200);
        assertThat(book.size()).isOne();
        String second = path + "/cases/" + book.at("/0/id").asText();
        String localPlan = prepareScopedPlan(path, second);
        post(localPlan + "/sign", Map.of("caseVersion", 3));
        assertThat(send("GET", second, null, 200).at("/plans/0/status").asText())
                .isEqualTo("ACTIVE");
        token = f.vet();
        assertThat(send("GET", first, null, 200).at("/plans/0/status").asText()).isEqualTo("DRAFT");
        post(plan + "/sign", Map.of("caseVersion", 3));
    }

    private String prepareScopedPlan(String farm, String path) throws Exception {
        version = 1;
        var source = send("GET", path, null, 200).at("/sources/0");
        post(path + "/notes", Map.of("kind", "CONFIRMATION", "body", "checked"));
        version = 2;
        var now = java.time.OffsetDateTime.now();
        var draft =
                post(
                        path + "/plans",
                        Map.of(
                                "incidentId",
                                source.get("id").asText(),
                                "locationVersion",
                                source.get("locationVersion").asLong(),
                                "body",
                                "observe",
                                "feedbackRequired",
                                "record",
                                "dueAt",
                                now.plusHours(1).toString(),
                                "followUpDueAt",
                                now.plusHours(3).toString()));
        version = 1;
        return farm + "/plans/" + draft.asText();
    }

    private void assertNoProfessionalAccess(String incident, String clinical, String plan)
            throws Exception {
        var summary = send("GET", incident, null, 200);
        assertThat(summary.get("canTriage").asBoolean()).isFalse();
        assertThat(summary.get("description").isNull()).isTrue();
        send("GET", clinical, null, 404);
        version = 3;
        send("POST", clinical + "/notes", Map.of("kind", "CONFIRMATION", "body", "invalid"), 404);
        version = 1;
        send("POST", plan + "/sign", Map.of("caseVersion", 3), 404);
    }

    @Test
    void vetVerificationRequired() throws Exception {
        var f = fieldSetup();
        var url = f.path() + "/members/" + f.vetId() + "/grants";
        var bindings = List.of(Map.of("role", "VET", "houseId", f.house()));
        var missing = Map.of("bindings", bindings);
        assertThat(
                        send(
                                        "POST",
                                        f.path() + "/invitations",
                                        Map.of(
                                                "targetIdentity",
                                                "missing" + suffix,
                                                "bindings",
                                                bindings),
                                        422)
                                .path("code")
                                .asText())
                .isEqualTo("VET_VERIFICATION_REQUIRED");
        send("PUT", url, missing, 422);
        UUID member = UUID.fromString(f.vetId());
        assertThat(
                        db.queryForObject(
                                "select count(*) from eligible_role_grant v join account a on"
                                        + " a.id=v.granted_by where v.role='VET' and v.membership_id=? and"
                                        + " a.login_norm=?",
                                Integer.class,
                                member,
                                "owner" + suffix))
                .isOne();
        // Simulate a pre-migration grant with no attestation.
        db.update("update role_grant set vet_verified_at=null where membership_id=?", member);
        assertThat(send("GET", f.path() + "/members", null, 200).toString()).contains("待核验");
        assertThat(send("GET", f.path() + "/duty-candidates", null, 200).toString())
                .doesNotContain(f.vetId());
        assertThat(
                        db.queryForObject(
                                "select count(*) from qualified_reviewer where farm_id=?::uuid",
                                Integer.class,
                                f.farm()))
                .isZero();
        token = f.vet();
        send("GET", f.path() + "/directory", null, 404);
        token = f.owner();
        send("PUT", url, Map.of("bindings", bindings, "vetVerified", true), 200);
        assertThat(send("GET", f.path() + "/members", null, 200).toString()).contains("已核验");
        assertThat(
                        db.queryForObject(
                                "select count(*) from audit_event where subject=? and"
                                        + " action='VET_VERIFIED_GRANT'",
                                Integer.class,
                                member))
                .isOne();
        token = f.vet();
        send("GET", f.path() + "/directory", null, 200);
        token = f.owner();
        version = 2;
        post(f.path() + "/members/" + member + "/suspend", Map.of("reason", "off duty"));
        assertThat(
                        db.queryForObject(
                                "select count(*) from eligible_role_grant where role='VET' and membership_id=? and"
                                        + " revoked_at is not null",
                                Integer.class,
                                member))
                .isOne();
    }

    @Test
    void legacyVetGrantKeepsOnlyWorkerRights() throws Exception {
        var f = fieldSetup();
        var mixed =
                List.of(
                        Map.of("role", "VET", "houseId", f.house()),
                        Map.of("role", "WORKER", "houseId", f.house()));
        db.update(
                "insert into account(login_norm,password_hash,admin) select ?,password_hash,false"
                        + " from account where login_norm=?",
                "dual" + suffix,
                "staff" + suffix);
        String url = f.path() + "/invitations";
        var input =
                Map.of("targetIdentity", "dual" + suffix, "bindings", mixed, "vetVerified", true);
        var invite = post(url, input);
        db.update(
                "update invitation set vet_verified_at=null where id=?::uuid",
                invite.get("id").asText());
        assertThat(send("GET", url, null, 200).toString()).contains("须重邀");
        var dual = sign("dual");
        send(
                "POST",
                "/invitations/accept",
                Map.of("invitationToken", invite.get("challenge").asText()),
                422);
        token = f.owner();
        epoch = 2;
        post(url + "/" + invite.get("id").asText() + "/revoke", Map.of());
        var fresh = post(url, input);
        token = dual;
        epoch = 1;
        accept(fresh);
        select(f.farm());
        assertThat(send("GET", "/me", null, 200).path("bindings").size()).isEqualTo(2);
        db.update(
                "update role_grant set vet_verified_at=null where role='VET' and membership_id"
                    + " in(select m.id from membership m join account a on a.id=m.account_id where"
                    + " a.login_norm=?)",
                "dual" + suffix);
        var identity = send("GET", "/me", null, 200);
        assertThat(identity.path("bindings").toString()).contains("WORKER").doesNotContain("VET");
        assertThat(
                        db.queryForObject(
                                "select is_vet from knowledge_reader(?::uuid,?::uuid,?::uuid,2)",
                                Boolean.class,
                                identity.at("/user/sessionId").asText(),
                                identity.at("/user/id").asText(),
                                f.farm()))
                .isFalse();
        send("POST", f.path() + "/incidents", f.report(), 201);
        assertThat(
                        db.queryForList(
                                "select role from duty_candidate where farm_id=?::uuid and"
                                        + " login_norm=?",
                                String.class,
                                f.farm(),
                                "dual" + suffix))
                .containsExactly("WORKER");
    }

    @Test
    void handoverNeedsAcceptanceAndIndependentReview() throws Exception {
        setup();
        String admin = sign("admin");
        var invite = register("M");
        String owner = sign("owner");
        accept(invite);
        String farm = invite.get("id").asText();
        select(farm);
        String path = "/farms/" + farm;
        var id =
                post(
                                path + "/handovers",
                                Map.of("targetIdentity", "staff" + suffix, "reason", "transfer"))
                        .asText();
        token = admin;
        epoch = 1;
        send("POST", "/platform/handovers/" + id + "/confirm", Map.of(), 403);
        String staff = sign("staff");
        post("/me/handovers/" + id + "/accept", Map.of());
        token = admin;
        version = 2;
        post("/platform/handovers/" + id + "/confirm", Map.of());
        token = owner;
        epoch = 2;
        send("GET", path + "/members", null, 404);
        token = staff;
        epoch = 1;
        select(farm);
        send("GET", path + "/members", null, 200);
    }

    UUID inventoryMedicine(Field f) {
        UUID manager = db.queryForObject("select id from account where login_norm=?", UUID.class, "owner" + suffix);
        UUID reviewer = db.queryForObject("select id from account where login_norm=?", UUID.class, "admin" + suffix);
        UUID grant = db.queryForObject("select id from role_grant where farm_id=?::uuid and role='VET'",UUID.class,f.farm());
        UUID category = db.queryForObject("insert into catalog_category(kind,name) values('MEDICINE',?) returning id",UUID.class,"stock-"+suffix);
        UUID entry = db.queryForObject("insert into catalog_entry(kind,code) values('MEDICINE',?) returning id",UUID.class,"INV"+suffix);
        return db.queryForObject("""
            insert into catalog_revision(kind,entry_id,revision,category_id,title,aliases,summary,cautions,submitted_by,
              reviewer_id,grant_id,expires_at,status)
            values('MEDICINE',?,1,?,'Synthetic medicine','','test stock only','not clinical advice',?,?,?,
             now()+interval '1 day','PUBLISHED') returning id
            """,UUID.class,entry,category,manager,reviewer,grant);
    }

    @Test
    void supplyReceiptReturnsAndRecall() throws Exception {
        var f = fieldSetup();
        var medicine = inventoryMedicine(f);
        token = f.owner();
        var path = f.path() + "/medicine-stock/lots";
        var lot = post(path, Map.of("medicineRevisionId", medicine, "lotNo", "QA-" + suffix, "unit", "box",
                "expiresOn", "2099-01-01", "quantity", "10", "reason", "test")).asText();
        var supply = path + "/" + lot + "/supply";
        var receipt = send("GET", supply, null, 200).at("/0/receiptId").asText();
        version = 1;
        var purchase = Map.of("action","PURCHASE","supplier","fixture","reference","QA1",
                "receiptId",receipt,"reason","fixture");
        token = f.worker();
        send("POST",supply,purchase,403);
        token = f.owner();
        post(supply,purchase);
        send("POST",supply,purchase,409);
        post(supply,Map.of("action","RECALL","reason","synthetic"));
        assertThat(send("GET",path,null,200).at("/0/usable").asBoolean(true)).isFalse();
        send("POST",path+"/"+lot+"/events",Map.of("kind","ISSUE","quantity","1","reason","test"),409);
        var returning = Map.of("action","RETURN","quantity","6","receiptId",receipt,"reason","test");
        key = UUID.randomUUID().toString();
        var result = post(supply,returning);
        assertThat(post(supply,returning)).isEqualTo(result);
        key = null;
        version = 2;
        send("POST",supply,returning,409);
        assertThat(send("GET",supply,null,200).at("/0/returned").asInt()).isEqualTo(6);
        assertThat(send("GET",path,null,200).at("/0/balance").asInt()).isEqualTo(4);
    }

    @Test
    void medicineInventoryLedger() throws Exception {
        var f = fieldSetup();
        var path = f.path() + "/medicine-stock";
        UUID medicine = inventoryMedicine(f);
        token = f.worker();
        send("GET",path+"/lots",null,403);
        send("GET",path+"/medicines",null,403);
        var input = Map.of("medicineRevisionId",medicine,"lotNo","QA-LOT-"+suffix,
                "unit","mL","quantity","10.500","reason","initial test receipt");
        send("POST",path+"/lots",input,403);
        token = f.vet();
        send("GET",path+"/lots",null,403);
        token = f.owner();
        assertThat(send("GET",path+"/medicines",null,200).toString()).contains(medicine.toString());
        assertThat(send("GET",path+"/lots",null,200).size()).isZero();
        key=UUID.randomUUID().toString();
        String lot=post(path+"/lots",input).asText();
        assertThat(post(path+"/lots",input).asText()).isEqualTo(lot);
        var changed=new HashMap<String,Object>(input);
        changed.put("quantity","11");
        send("POST",path+"/lots",changed,409);
        key=null;
        send("POST",path+"/lots",input,409);
        var events=path+"/lots/"+lot+"/events";
        assertThat(send("GET",events,null,200).size()).isOne();
        version=1;
        var denied = send("POST",events,Map.of("kind","ISSUE","quantity","11","reason","too many"),409);
        assertThat(denied.path("code").asText()).isEqualTo("INVALID_STOCK_BALANCE");
        assertThat(db.queryForObject("select count(*) from medicine_stock_event where lot_id=?::uuid",
                Long.class, lot)).isEqualTo(1L);
        assertThat(db.queryForObject("select balance from medicine_stock_lot where id=?::uuid",
                java.math.BigDecimal.class, lot)).isEqualByComparingTo("10.500");
        send("POST",events,Map.of("kind","ISSUE","quantity","0.0001","reason","fraction"),422);
        var issue=Map.of("kind","ISSUE","quantity","2.500","reason","actual test issue");
        key=UUID.randomUUID().toString();
        String issued=post(events,issue).asText();
        assertThat(post(events,issue).asText()).isEqualTo(issued);
        key=null;
        send("POST",events,issue,412);
        version=2;
        String counted=post(events,Map.of("kind","COUNT","quantity","9.125","reason","count test")).asText();
        version=3;
        send("POST",events,Map.of("kind","REVERSAL","reversedEventId",issued,"reason","old event"),409);
        post(events,Map.of("kind","REVERSAL","reversedEventId",counted,"reason","reconcile count"));
        version=4;
        send("POST",events,Map.of("kind","REVERSAL","reversedEventId",counted,"reason","duplicate reverse"),409);
        var receipt=post(events,Map.of("kind","RECEIPT","quantity","1.250","reason","second receipt"));
        assertThat(receipt.isTextual()).isTrue();
        var list=send("GET",path+"/lots",null,200);
        assertThat(list.size()).isOne();
        assertThat(list.get(0).path("balance").decimalValue()).isEqualByComparingTo("9.250");
        assertThat(list.get(0).path("rowVersion").asInt()).isEqualTo(5);
        var lotView = list.get(0);
        Set<String> lotKeys = new HashSet<>();
        lotView.fieldNames().forEachRemaining(lotKeys::add);
        assertThat(lotKeys).containsExactlyInAnyOrder("id","medicineRevisionId","title","code",
                "revision","catalogStatus","valid","lotNo","unit","expiresOn","balance","rowVersion","createdAt","medicineEntryId","expiryStatus","usable","recallReason");
        assertThat(lotView.path("balance").isNumber()).isTrue();
        assertThat(lotView.path("valid").isBoolean()).isTrue();
        assertThat(lotView.path("expiresOn").isNull()).isTrue();
        assertThat(lotView.path("id").asText()).isEqualTo(lot);

        var history=send("GET",events,null,200);
        assertThat(history.size()).isEqualTo(5);
        assertThat(history.get(1).path("kind").asText()).isEqualTo("REVERSAL");
        assertThat(history.get(2).path("reversed").asBoolean()).isTrue();
        Set<String> eventKeys = new HashSet<>();
        history.get(0).fieldNames().forEachRemaining(eventKeys::add);
        assertThat(eventKeys).containsExactlyInAnyOrder("id","kind","delta","balance","version",
                "reason","happenedAt","actor","reversedEventId","reversed","sourceType","prescriptionId","sourceId");
        assertThat(history.get(0).path("reversedEventId").isNull()).isTrue();
        assertThat(history.get(0).path("delta").isNumber()).isTrue();

        assertThat(send("GET",events+"?before=3",null,200).size()).isEqualTo(2);
        assertThat(db.queryForObject("select sum(delta) from medicine_stock_event where lot_id=?::uuid",
                java.math.BigDecimal.class,lot)).isEqualByComparingTo("9.250");
        // Other farm manager, even with valid role, cannot open the same lot identifier.
        sign("admin");
        var other=register("INV");
        sign("owner");
        accept(other);
        select(other.path("id").asText());
        var otherPath="/farms/"+other.path("id").asText()+"/medicine-stock";
        assertThat(send("GET",otherPath+"/lots",null,200).size()).isZero();
        send("GET",otherPath+"/lots/"+lot+"/events",null,404);
        send("POST",otherPath+"/lots/"+lot+"/events",issue,404);
        send("GET",path+"/lots",null,404);
    }

    @Test
    void articlePublicationLifecycle() throws Exception {
        var f = fieldSetup();
        String platform = "/platform/articles", reader = f.path() + "/articles";
        var input = new HashMap<String, Object>(Map.of("title", "QA article " + suffix,
                "category", "生物安全", "summary", "Synthetic article summary",
                "body", "Plain text <script>not executed</script>", "source", "QA source"));
        token = f.worker();
        send("POST", platform, input, 403);
        send("GET", platform, null, 403);
        send("GET", "/farms/" + UUID.randomUUID() + "/articles", null, 404);
        sign("admin");
        key = UUID.randomUUID().toString();
        String id = send("POST", platform, input, 201).asText();
        assertThat(send("POST", platform, input, 201).asText()).isEqualTo(id);
        key = null;
        String detail = platform + "/" + id;
        assertThat(send("GET", detail, null, 200).path("status").asText()).isEqualTo("DRAFT");
        assertThat(send("GET", platform + "?query=" + suffix, null, 200).path("total").asLong()).isEqualTo(1);
        token = f.owner(); epoch = 2;
        send("GET", reader + "/" + id, null, 404);
        assertThat(send("GET", reader + "?query=" + suffix, null, 200).path("total").asLong()).isZero();
        sign("admin");
        input.put("summary", "Updated summary");
        send("PUT", detail, input, 200);
        send("PUT", detail, input, 409);
        version = 2;
        post(detail + "/publish", Map.of("reason", "QA publication"));
        version = 3;
        send("PUT", detail, input, 409);
        assertThat(send("GET", detail, null, 200).path("publishedAt").isTextual()).isTrue();
        for (String readerToken : List.of(f.owner(), f.worker(), f.vet())) {
            token = readerToken; epoch = 2;
            var found = send("GET", reader + "?query=" + suffix + "&size=1", null, 200);
            assertThat(found.path("total").asLong()).isEqualTo(1);
            assertThat(found.at("/items/0/id").asText()).isEqualTo(id);
            assertThat(found.at("/items/0").has("body")).isFalse();
            assertThat(send("GET", reader + "/" + id, null, 200).path("body").asText()).contains("<script>");
            send("POST", detail + "/withdraw", Map.of("reason", "denied"), 403);
        }
        sign("admin");
        post(detail + "/withdraw", Map.of("reason", "QA withdrawal"));
        token = f.worker(); epoch = 2;
        send("GET", reader + "/" + id, null, 404);
        assertThat(send("GET", reader + "?query=" + suffix, null, 200).path("total").asLong()).isZero();
        sign("admin");
        version = 4;
        post(detail + "/archive", Map.of("reason", "QA archive"));
        assertThat(send("GET", platform + "?query=" + suffix, null, 200).path("total").asLong()).isZero();
        assertThat(send("GET", platform + "?query=" + suffix + "&status=ARCHIVED", null, 200).path("total").asLong()).isEqualTo(1);
        version = 5;
        post(detail + "/restore", Map.of("reason", "QA restore"));
        assertThat(send("GET", detail, null, 200).path("status").asText()).isEqualTo("DRAFT");
        assertThat(db.queryForObject("select count(*) from audit_event where subject=?::uuid", Long.class, id)).isGreaterThanOrEqualTo(6L);
        assertThat(db.queryForObject("select count(*) from pg_attribute where attrelid='health_article'::regclass and attnum>0 and not attisdropped and col_description(attrelid,attnum) is not null", Long.class)).isEqualTo(14L);
    }

    private String uploadArticleImage(byte[] bytes, String name, String mime, String command, int expected) throws Exception {
        var request = org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart("/api/v1/platform/articles/images")
                .file(new org.springframework.mock.web.MockMultipartFile("file",name,mime,bytes))
                .header("Authorization","Bearer "+token).header("X-Context-Version",epoch).header("Idempotency-Key",command);
        var response = mvc.perform(request).andReturn().getResponse();
        assertThat(response.getStatus()).isEqualTo(expected);
        return expected == 201 ? json.readTree(response.getContentAsByteArray()).path("imageId").asText() : "";
    }

    private byte[] articleImageBytes(String path, int expected) throws Exception {
        var response = mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/api/v1"+path)
                .header("Authorization","Bearer "+token).header("X-Context-Version",epoch)).andReturn().getResponse();
        assertThat(response.getStatus()).as(path).isEqualTo(expected);
        if (expected == 200) {
            assertThat(response.getContentType()).startsWith("image/");
            assertThat(response.getHeader("Cache-Control")).contains("no-store");
            assertThat(response.getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
        }
        return response.getContentAsByteArray();
    }

    @Test
    void articleImagesUsePrivateStoragePublicationAuthorizationAndSafeRaster() throws Exception {
        var f=fieldSetup();
        String platform="/platform/articles", reader=f.path()+"/articles", command=UUID.randomUUID().toString();
        var pngOut=new java.io.ByteArrayOutputStream();
        var original=new java.awt.image.BufferedImage(48,32,java.awt.image.BufferedImage.TYPE_INT_RGB);
        original.setRGB(0,0,0x4422aa);
        javax.imageio.ImageIO.write(original,"PNG",pngOut);
        var png=pngOut.toByteArray();
        token=f.worker(); epoch=2;
        uploadArticleImage(png,"cover.png","image/png",command,403);
        sign("admin");
        uploadArticleImage(png,"cover.svg","image/svg+xml",command,422);
        uploadArticleImage(png,"cover.jpg","image/jpeg",command,422);
        uploadArticleImage("<svg/>".getBytes(java.nio.charset.StandardCharsets.UTF_8),"cover.png","image/png",command,422);
        String cover=uploadArticleImage(png,"cover.png","image/png",command,201);
        assertThat(uploadArticleImage(png,"cover.png","image/png",command,201)).isEqualTo(cover);
        String inline=uploadArticleImage(png,"body.png","image/png",UUID.randomUUID().toString(),201);
        String unlinked=uploadArticleImage(png,"private.png","image/png",UUID.randomUUID().toString(),201);
        assertThat(javax.imageio.ImageIO.read(new java.io.ByteArrayInputStream(articleImageBytes(platform+"/images/"+cover+"/content",200))).getWidth()).isEqualTo(48);
        var fields=new HashMap<String,Object>(Map.of("title","QA media "+suffix,"category","生物安全","summary","synthetic", "body","![外链](https://example.test/a.png)","source","QA"));
        send("POST",platform,fields,422);
        fields.put("body","![内容](article-image:"+inline+")"); fields.put("coverImageId",UUID.randomUUID().toString());
        send("POST",platform,fields,422);
        fields.put("coverImageId",cover);
        String article=send("POST",platform,fields,201).asText();
        String detail=platform+"/"+article, farmDetail=reader+"/"+article;
        assertThat(send("GET",detail,null,200).path("imageIds").get(0).asText()).isEqualTo(inline);
        token=f.worker();epoch=2;
        articleImageBytes(farmDetail+"/images/"+cover+"/content",404);
        articleImageBytes(platform+"/images/"+cover+"/content",403);
        sign("admin");
        post(detail+"/publish",Map.of("reason","QA publish"));
        for(String viewer:List.of(f.worker(),f.owner(),f.vet())) {
            token=viewer;epoch=2;
            assertThat(send("GET",farmDetail,null,200).path("coverImageId").asText()).isEqualTo(cover);
            assertThat(articleImageBytes(farmDetail+"/images/"+cover+"/content",200)).isNotEmpty();
            assertThat(articleImageBytes(farmDetail+"/images/"+inline+"/content",200)).isNotEmpty();
            articleImageBytes(farmDetail+"/images/"+unlinked+"/content",404);
            articleImageBytes("/farms/"+UUID.randomUUID()+"/articles/"+article+"/images/"+cover+"/content",404);
        }
        sign("admin");version=2;
        post(detail+"/withdraw",Map.of("reason","QA withdrawal"));
        token=f.worker();epoch=2;
        articleImageBytes(farmDetail+"/images/"+inline+"/content",404);
        sign("admin");
        assertThat(articleImageBytes(platform+"/images/"+inline+"/content",200)).isNotEmpty();
        assertThat(db.queryForObject("select count(*) from health_article_image where id in (?::uuid,?::uuid,?::uuid)",Long.class,cover,inline,unlinked)).isEqualTo(3L);
    }

    @Test
    void profilePrivacyAndDisabledEmail() throws Exception {
        setup();
        String admin = sign("admin");
        var profile = send("GET", "/me/profile", null, 200);
        assertThat(profile.path("emailVerificationEnabled").asBoolean()).isFalse();
        assertThat(profile.path("rowVersion").asLong()).isEqualTo(1);
        var input = Map.of("displayName","测试昵称","realName","测试姓名","phone","+86 123456789",
                "bio","合成资料","email","Contact@Example.test");
        var edited = send("PUT", "/me/profile", input, 200);
        assertThat(edited.path("displayName").asText()).isEqualTo("测试昵称");
        assertThat(edited.path("email").asText()).isEqualTo("contact@example.test");
        assertThat(edited.path("emailVerifiedAt").isNull()).isTrue();
        send("PUT", "/me/profile", input, 409);
        send("POST", "/me/profile/email/code", Map.of("email","contact@example.test"), 403);
        send("POST", "/me/profile/email/verify", Map.of("email","contact@example.test","code","123456"), 403);
        version = 2;
        var image = new java.awt.image.BufferedImage(64, 48, java.awt.image.BufferedImage.TYPE_INT_RGB);
        var out = new java.io.ByteArrayOutputStream();
        javax.imageio.ImageIO.write(image,"png",out);
        var png = new org.springframework.mock.web.MockMultipartFile("file","avatar.png","image/png",out.toByteArray());
        var upload = org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart("/api/v1/me/profile/avatar")
                .file(png).header("Authorization","Bearer "+token).header("X-Context-Version",epoch).header("If-Match","\"2\"");
        var response = mvc.perform(upload).andReturn().getResponse();
        assertThat(response.getStatus()).isEqualTo(200);
        var body = json.readTree(response.getContentAsByteArray());
        assertThat(body.path("avatarData").asText()).startsWith("data:image/png;base64,");
        var bytes = java.util.Base64.getDecoder().decode(body.path("avatarData").asText().split(",",2)[1]);
        var normalized = javax.imageio.ImageIO.read(new java.io.ByteArrayInputStream(bytes));
        assertThat(normalized.getWidth()).isEqualTo(192);
        assertThat(normalized.getHeight()).isEqualTo(192);
        var svg = new org.springframework.mock.web.MockMultipartFile("file","bad.svg","image/svg+xml","<svg/>".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        var rejected = org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart("/api/v1/me/profile/avatar")
                .file(svg).header("Authorization","Bearer "+token).header("X-Context-Version",epoch).header("If-Match","\"3\"");
        assertThat(mvc.perform(rejected).andReturn().getResponse().getStatus()).isEqualTo(422);
        sign("owner");
        var other = send("GET","/me/profile",null,200);
        assertThat(other.path("displayName").asText()).isEmpty();
        assertThat(other.path("avatarData").isNull()).isTrue();
        token = admin; version = 3;
        assertThat(send("DELETE","/me/profile/avatar",null,200).path("avatarData").isNull()).isTrue();
        assertThat(send("GET","/me",null,200).at("/user/admin").asBoolean()).isTrue();
    }

    int version = 1;
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired JdbcTemplate db;
    String token = "";
    int epoch = 1;
    String key;
    String password = UUID.randomUUID().toString();
    String suffix = UUID.randomUUID().toString().substring(0, 8);

    JsonNode send(String method, String path, Object body, int expected) throws Exception {
        var req =
                request(HttpMethod.valueOf(method), "/api/v1" + path)
                        .with(
                                r -> {
                                    // Separate simulated clients per scenario without relaxing
                                    // production limits.
                                    r.setRemoteAddr(
                                            "2001:db8::"
                                                    + suffix.substring(0, 4)
                                                    + ":"
                                                    + suffix.substring(4));
                                    return r;
                                })
                        .header("Authorization", "Bearer " + token)
                        .header("X-Context-Version", epoch)
                        .header("If-Match", "\"" + version + "\"")
                        .header("Idempotency-Key", key == null ? UUID.randomUUID() : key)
                        .contentType("application/json");
        if (body != null) req.content(json.writeValueAsBytes(body));
        var res = mvc.perform(req).andReturn().getResponse();
        assertThat(res.getStatus()).as(path).isEqualTo(expected);
        return json.readTree(res.getContentAsByteArray());
    }

    JsonNode post(String path, Object body) throws Exception {
        return send("POST", path, body, 200);
    }

    String sign(String name) throws Exception {
        epoch = 1;
        token =
                send(
                                "POST",
                                "/auth/sessions",
                                Map.of(
                                        "login",
                                        name + suffix,
                                        "password",
                                        password,
                                        "deviceKey",
                                        "test"),
                                201)
                        .get("accessToken")
                        .asText();
        return token;
    }

    void select(String id) throws Exception {
        send("PUT", "/me/context", Map.of("spaceId", id, "contextVersion", epoch), 200);
        epoch++;
    }

    void setup() throws Exception {
        var hash =
                new org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder()
                        .encode(password);
        for (String name : List.of("admin", "owner", "staff"))
            db.update(
                    "insert into account(login_norm,password_hash,admin) values(?,?,?)",
                    name + suffix,
                    hash,
                    name.equals("admin"));
    }

    JsonNode register(String code) throws Exception {
        return post(
                "/platform/farms",
                Map.of(
                        "code",
                        code + suffix,
                        "name",
                        "Test",
                        "timezone",
                        "Asia/Shanghai",
                        "targetIdentity",
                        "owner" + suffix));
    }

    void accept(JsonNode invite) throws Exception {
        post("/invitations/accept", Map.of("invitationToken", invite.get("challenge").asText()));
    }

    @Test
    void scopeAndBalances() throws Exception {
        setup();
        send("GET", "/me", null, 401);
        sign("admin");
        var a = register("A");
        var b = register("B");
        String id = a.get("id").asText(),
                path = "/farms/" + id,
                other = "/farms/" + b.get("id").asText();
        send("GET", path + "/directory", null, 404);
        String owner = sign("owner");
        accept(a);
        accept(b);
        select(id);
        send("GET", other + "/directory", null, 404);
        send("POST", other + "/houses", Map.of("name", "test", "code", "X"), 404);
        send("GET", "/platform/accounts", null, 403);
        String house = post(path + "/houses", Map.of("code", "H", "name", "house")).asText();
        String pen =
                post(path + "/pens", Map.of("code", "P", "name", "one", "houseId", house)).asText();
        String pen2 =
                post(path + "/pens", Map.of("code", "Q", "name", "two", "houseId", house)).asText();
        String batch = post(path + "/batches", Map.of("code", "B")).asText();
        var position = Map.of("batchId", batch, "penId", pen, "version", 0);
        var input = Map.of("target", position, "count", 20, "reason", "in");
        key = UUID.randomUUID().toString();
        var receipt = post(path + "/stock-events", input);
        assertThat(post(path + "/stock-events", input)).isEqualTo(receipt);
        key = null;
        send("POST", path + "/pens/" + pen + "/disable", Map.of("reason", "test"), 409);
        send("POST", path + "/stock-events", input, 412);
        post(
                path + "/stock-events",
                Map.of(
                        "source",
                        Map.of("batchId", batch, "penId", pen, "version", 1),
                        "target",
                        Map.of("batchId", batch, "penId", pen2, "version", 0),
                        "count",
                        8,
                        "reason",
                        "transfer"));
        var balances = send("GET", path + "/directory", null, 200).get("balances");
        assertThat(balances.get(0).get("count").asInt() + balances.get(1).get("count").asInt())
                .isEqualTo(20);
        var invite =
                post(
                        path + "/invitations",
                        Map.of(
                                "targetIdentity",
                                "staff" + suffix,
                                "vetVerified",
                                true,
                                "bindings",
                                List.of(
                                        Map.of("role", "WORKER", "penId", pen),
                                        Map.of("role", "VET"))));
        String staff = sign("staff");
        accept(invite);
        select(id);
        var view = send("GET", path + "/directory", null, 200);
        assertThat(view.get("pens").size()).isOne();
        assertThat(view.get("balances").get(0).get("count").asInt()).isEqualTo(12);
        send("POST", path + "/stock-events", input, 403);
        token = owner;
        var members = send("GET", path + "/members", null, 200);
        for (var m : members)
            if (m.get("login").asText().startsWith("staff"))
                post(
                        path + "/members/" + m.get("id").asText() + "/suspend",
                        Map.of("reason", "test"));
        token = staff;
        send("GET", path + "/directory", null, 404);
        String session = send("GET", "/me", null, 200).at("/user/sessionId").asText();
        send("DELETE", "/me/sessions/" + session, null, 204);
        send("GET", "/me", null, 401);
    }

    @Test
    void resetRevokesSessions() throws Exception {
        setup();
        String admin = sign("admin");
        var staff = sign("staff");
        token = admin;
        var id =
                db.queryForObject(
                        "select id from account where login_norm=?", UUID.class, "staff" + suffix);
        var challenge =
                post("/platform/accounts/" + id + "/challenge", Map.of("reason", "reset"))
                        .get("challenge")
                        .asText();
        var body = Map.of("challenge", challenge, "newPassword", UUID.randomUUID().toString());
        send("POST", "/auth/password-resets", body, 204);
        send("POST", "/auth/password-resets", body, 400);
        token = staff;
        send("GET", "/me", null, 401);
    }
}
