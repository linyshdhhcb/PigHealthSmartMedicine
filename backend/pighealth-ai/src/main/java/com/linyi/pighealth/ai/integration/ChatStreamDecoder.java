package com.linyi.pighealth.ai.integration;

import static com.linyi.pighealth.system.exception.ApiError.require;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.ObjectReader;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.linyi.pighealth.system.exception.ApiError;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.function.Consumer;

/** Decode only the text of a single assistant choice. SSE boundaries need not align with HTTP or UTF-8. */
final class ChatStreamDecoder {
    private static final int MAX_EVENT = 256 * 1024;
    private static final String INVALID = "MODEL_INVALID_RESPONSE";
    private final ByteArrayOutputStream line = new ByteArrayOutputStream();
    private final StringBuilder data = new StringBuilder();
    private final StringBuilder answer = new StringBuilder();
    private final ObjectNode result;
    private final ObjectReader reader;
    private final Consumer<String> onContent;
    private boolean stopped, afterCr;
    private int remaining = 16 * 1024 * 1024;

    ChatStreamDecoder(ObjectMapper json, Consumer<String> onContent) {
        this.result = json.createObjectNode();
        this.reader = json.readerFor(JsonNode.class)
                .with(DeserializationFeature.FAIL_ON_READING_DUP_TREE_KEY)
                .with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);
        this.onContent = onContent;
    }

    JsonNode accept(ByteBuffer part) {
        remaining -= part.remaining();
        require(remaining >= 0, 502, INVALID);
        while (part.hasRemaining()) {
            byte b = part.get();
            boolean lf = afterCr && b == '\n';
            afterCr = b == '\r';
            if (lf) continue;
            if (b != '\r' && b != '\n') {
                require(line.size() < MAX_EVENT, 502, INVALID);
                line.write(b);
            } else if (line.size() > 0) {
                field();
                line.reset();
            } else if (!data.isEmpty()) {
                String event = data.toString();
                data.setLength(0);
                if ("[DONE]".equals(event)) {
                    require(stopped && !answer.toString().isBlank(), 502, "MODEL_INCOMPLETE");
                    result.putArray("choices").addObject().put("finish_reason", "stop")
                            .putObject("message").put("content", answer.toString());
                    return result;
                }
                chunk(event);
            }
        }
        return null;
    }

    private void field() {
        String value;
        try {
            value = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(line.toByteArray())).toString();
        } catch (IOException malformed) {
            throw new ApiError(502, INVALID);
        }
        if (value.startsWith("event:")) require(!value.substring(6).strip().equals("error"), 502, INVALID);
        if (!value.startsWith("data:")) return;
        if (!data.isEmpty()) data.append('\n');
        data.append(value, value.startsWith("data: ") ? 6 : 5, value.length());
        require(data.length() <= MAX_EVENT, 502, INVALID);
    }

    private void chunk(String event) {
        JsonNode node;
        try {
            node = reader.readValue(event);
        } catch (IOException malformed) {
            throw new ApiError(502, INVALID);
        }
        require(node != null && node.isObject() && !node.hasNonNull("error"), 502, INVALID);
        var choices = node.path("choices");
        require(choices.isArray(), 502, INVALID);
        if (node.hasNonNull("usage")) {
            require(node.path("usage").isObject(), 502, INVALID);
            result.set("usage", node.get("usage"));
            if (choices.isEmpty() && stopped) return;
        }
        require(!stopped && choices.size() == 1, 502, INVALID);
        var choice = choices.get(0);
        var index = choice.path("index");
        require(index.isMissingNode() || index.isIntegralNumber() && index.canConvertToInt() && index.intValue() == 0,
                502, INVALID);
        require(!choice.hasNonNull("message") && !choice.hasNonNull("error")
                        && !choice.hasNonNull("tool_calls") && !choice.hasNonNull("function_call"),
                502, INVALID);
        var delta = choice.path("delta");
        String finish = choice.path("finish_reason").textValue();
        require(!"content_filter".equals(finish) && !delta.hasNonNull("refusal"), 502, "MODEL_FILTERED");
        require(!choice.hasNonNull("finish_reason") || "stop".equals(finish), 502, "MODEL_INCOMPLETE");
        stopped = "stop".equals(finish);
        if (stopped && !choice.hasNonNull("delta")) return;
        require(delta.isObject() && !delta.hasNonNull("error")
                && (!delta.hasNonNull("role") || "assistant".equals(delta.path("role").textValue())), 502, INVALID);
        require(!delta.hasNonNull("function_call") && (!delta.hasNonNull("tool_calls")
                        || delta.path("tool_calls").isArray() && delta.path("tool_calls").isEmpty()),
                502, "MODEL_INCOMPLETE");
        if (!delta.hasNonNull("content")) return;
        String text = delta.get("content").textValue();
        require(text != null && text.length() <= 1200 - answer.length(), 502, INVALID);
        if (text.isEmpty()) return;
        answer.append(text);
        onContent.accept(text);
    }
}
