package com.linyi.pighealth.ai.integration;

import com.fasterxml.jackson.databind.*;
import com.linyi.pighealth.system.exception.ApiError;

import org.springframework.stereotype.Component;

import java.net.http.*;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;

@Component
public class ModelTransport {
    private final ModelEndpoints endpoints;
    private final ObjectMapper json;
    private final HttpClient client =
            HttpClient.newBuilder()
                    .connectTimeout(Duration.ofSeconds(5))
                    .followRedirects(HttpClient.Redirect.NEVER)
                    .build();

    public ModelTransport(ModelEndpoints endpoints, ObjectMapper json) {
        this.endpoints = endpoints;
        this.json = json;
    }

    public JsonNode send(ModelEndpoints.Route route, int seconds, Object payload) {
        try {
            var request =
                    HttpRequest.newBuilder(route.uri())
                            .header("Content-Type", "application/json")
                            .timeout(Duration.ofSeconds(seconds))
                            .POST(
                                    HttpRequest.BodyPublishers.ofByteArray(
                                            json.writeValueAsBytes(payload)));
            if (route.needsKey()) request.header("Authorization", "Bearer " + endpoints.key(route));
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(seconds);
            var response = client.send(request.build(), HttpResponse.BodyHandlers.ofPublisher());
            var stream = new LimitedBody();
            response.body().subscribe(stream);
            try {
                if (response.statusCode() / 100 != 2) throw new ApiError(502, "MODEL_HTTP_ERROR");
                return json.readerFor(JsonNode.class)
                        .with(DeserializationFeature.FAIL_ON_READING_DUP_TREE_KEY)
                        .with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
                        .readValue(
                                stream.result.get(
                                        Math.max(0, deadline - System.nanoTime()),
                                        TimeUnit.NANOSECONDS));
            } finally {
                stream.cancel();
            }
        } catch (com.fasterxml.jackson.core.JsonProcessingException malformed) {
            throw new ApiError(502, "MODEL_INVALID_RESPONSE");
        } catch (ApiError e) {
            throw e;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ApiError(503, "MODEL_INTERRUPTED");
        } catch (TimeoutException | HttpTimeoutException e) {
            throw new ApiError(504, "MODEL_TIMEOUT");
        } catch (Exception ignored) {
            throw new ApiError(502, "MODEL_UNAVAILABLE");
        }
    }

    private static class LimitedBody implements Flow.Subscriber<List<java.nio.ByteBuffer>> {
        private final java.io.ByteArrayOutputStream buffer = new java.io.ByteArrayOutputStream();
        private final CompletableFuture<byte[]> result = new CompletableFuture<>();
        private volatile Flow.Subscription subscription;

        public void onSubscribe(Flow.Subscription sub) {
            subscription = sub;
            if (result.isDone()) sub.cancel();
            else sub.request(1);
        }

        public void onNext(List<java.nio.ByteBuffer> data) {
            for (var part : data) {
                if (part.remaining() > 16 * 1024 * 1024 - buffer.size()) {
                    cancel();
                    return;
                }
                byte[] bytes = new byte[part.remaining()];
                part.get(bytes);
                buffer.writeBytes(bytes);
            }
            subscription.request(1);
        }

        public void onError(Throwable failure) {
            result.completeExceptionally(failure);
        }

        public void onComplete() {
            result.complete(buffer.toByteArray());
        }

        void cancel() {
            result.cancel(false);
            var sub = subscription;
            if (sub != null) sub.cancel();
        }
    }
}
