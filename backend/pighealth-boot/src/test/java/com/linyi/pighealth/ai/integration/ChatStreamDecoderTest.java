package com.linyi.pighealth.ai.integration;

import static org.assertj.core.api.Assertions.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.linyi.pighealth.system.exception.ApiError;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class ChatStreamDecoderTest {
    private final List<String> output = new ArrayList<>();
    private final ChatStreamDecoder decoder = new ChatStreamDecoder(new ObjectMapper(), output::add);

    private ByteBuffer frame(String value) {
        return StandardCharsets.UTF_8.encode("data: " + value + "\r\n\r\n");
    }

    @Test
    void splitUtf8AndEventBoundariesAreIndependentAndReasoningStaysHidden() {
        String events = """
                : heartbeat

                data: {"choices":[{"index":0,"delta":{"role":"assistant","reasoning_content":"hidden"}}]}

                data: {"choices":[
                data: {"index":0,"delta":{"content":"资料🌱"}}]}

                data:{"choices":[{"delta":{"content":" [K1]"},"finish_reason":"stop"}]}

                data: {"choices":[],"usage":{"prompt_tokens":7,"completion_tokens":3}}

                """.replace("\n", "\r\n");
        for (byte b : events.getBytes(StandardCharsets.UTF_8))
            assertThat(decoder.accept(ByteBuffer.wrap(new byte[] {b}))).isNull();
        assertThat(output).containsExactly("资料🌱", " [K1]");
        var result = decoder.accept(frame("[DONE]"));
        assertThat(result.at("/choices/0/message/content").asText()).isEqualTo("资料🌱 [K1]");
        assertThat(result.at("/usage/completion_tokens").asInt()).isEqualTo(3);
        assertThat(result.toString()).doesNotContain("hidden");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "[DONE]", "not-json", "{\"choices\":[]}{}",
            "{\"choices\":[{\"index\":1,\"delta\":{\"content\":\"no\"}}]}",
            "{\"choices\":[{\"delta\":{\"content\":\"no\",\"content\":\"no\"}}]}",
            "{\"choices\":[{\"delta\":{\"content\":\"no\",\"role\":\"system\"}}]}",
            "{\"choices\":[{\"delta\":{\"content\":\"no\",\"refusal\":\"hidden\"}}]}",
            "{\"choices\":[{\"delta\":{\"content\":\"no\",\"tool_calls\":[{}]}}]}",
            "{\"choices\":[{\"delta\":{\"content\":\"no\",\"function_call\":{}}}]}",
            "{\"choices\":[{\"delta\":{\"content\":\"no\"},\"finish_reason\":\"length\"}]}",
            "{\"choices\":[{\"delta\":{\"content\":\"no\"},\"finish_reason\":\"content_filter\"}]}",
            "{\"choices\":[{\"delta\":{\"content\":\"no\"}}],\"error\":\"hidden\"}"
    })
    void invalidFramesNeverReachTheConsumer(String data) {
        assertThatThrownBy(() -> decoder.accept(frame(data))).isInstanceOf(ApiError.class)
                .hasNoCause().hasMessageStartingWith("MODEL_");
        assertThat(output).isEmpty();
    }

    @Test
    void rejectsOversizedContentBeforeEmitting() {
        var event = frame("{\"choices\":[{\"delta\":{\"content\":\"" + "超".repeat(1201) + "\"}}]}");
        assertThatThrownBy(() -> decoder.accept(event)).hasMessage("MODEL_INVALID_RESPONSE");
        assertThat(output).isEmpty();
    }
}
