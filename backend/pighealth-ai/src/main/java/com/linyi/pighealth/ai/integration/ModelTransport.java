package com.linyi.pighealth.ai.integration;

import com.fasterxml.jackson.databind.*;
import com.linyi.pighealth.system.exception.ApiError;

import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.http.*;
import java.nio.ByteBuffer;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;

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

    private HttpRequest.Builder request(ModelEndpoints.Route route, int seconds, Object payload) throws IOException {
        var builder = HttpRequest.newBuilder(route.uri())
                .header("Content-Type", "application/json")
                .timeout(Duration.ofSeconds(seconds))
                .POST(HttpRequest.BodyPublishers.ofByteArray(json.writeValueAsBytes(payload)));
        if (route.needsKey()) builder.header("Authorization", "Bearer " + endpoints.key(route));
        return builder;
    }

    public JsonNode send(ModelEndpoints.Route route, int seconds, Object payload) {
        try {
            var request = request(route, seconds, payload);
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

    /** Read one batch at a time on the caller's thread, preserving its request and authorization context. */
    public JsonNode stream(ModelEndpoints.Route route, int seconds, Object payload, Consumer<String> onContent) {
        var body = new StreamingBody();
        try {
            var request = request(route, seconds, payload).header("Accept", "text/event-stream").build();
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(seconds);
            var response = client.send(request, HttpResponse.BodyHandlers.ofPublisher());
            response.body().subscribe(body);
            if (response.statusCode() / 100 != 2) throw new ApiError(502, "MODEL_HTTP_ERROR");
            String type = response.headers().firstValue("Content-Type").orElse("").split(";", 2)[0];
            if (!"text/event-stream".equalsIgnoreCase(type.strip()))
                throw new ApiError(502, "MODEL_INVALID_RESPONSE");
            var decoder = new ChatStreamDecoder(json, onContent);
            return body.read(decoder, deadline);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ApiError(503, "MODEL_INTERRUPTED");
        } catch (HttpTimeoutException e) {
            throw new ApiError(504, "MODEL_TIMEOUT");
        } catch (IOException e) {
            throw new ApiError(502, "MODEL_UNAVAILABLE");
        } finally {
            body.cancel();
        }
    }

    private static final class StreamingBody implements Flow.Subscriber<List<ByteBuffer>> {
        // One outstanding request plus a possible terminal notification.
        private final BlockingQueue<List<ByteBuffer>> batches = new ArrayBlockingQueue<>(2);
        private volatile Flow.Subscription subscription;
        private volatile boolean cancelled;
        private static final List<ByteBuffer> END = new ArrayList<>();

        public void onSubscribe(Flow.Subscription sub) {
            subscription = sub;
            if (cancelled) sub.cancel();
            else sub.request(1);
        }

        public void onNext(List<ByteBuffer> data) { batches.add(data); }
        public void onError(Throwable failure) { batches.add(END); }
        public void onComplete() { batches.add(END); }

        JsonNode read(ChatStreamDecoder decoder, long deadline) throws InterruptedException {
            while (true) {
                long remaining = deadline - System.nanoTime();
                var batch = remaining > 0 ? batches.poll(remaining, TimeUnit.NANOSECONDS) : null;
                if (batch == null) throw new ApiError(504, "MODEL_TIMEOUT");
                if (batch == END) throw new ApiError(502, "MODEL_INCOMPLETE");
                for (var part : batch) {
                    var complete = decoder.accept(part);
                    if (complete != null) return complete;
                }
                subscription.request(1);
            }
        }

        void cancel() {
            cancelled = true;
            var sub = subscription;
            if (sub != null) sub.cancel();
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
