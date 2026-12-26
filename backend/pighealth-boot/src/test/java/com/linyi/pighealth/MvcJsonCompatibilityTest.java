package com.linyi.pighealth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.http.MediaType.APPLICATION_JSON;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.mock.http.MockHttpInputMessage;
import org.springframework.mock.http.MockHttpOutputMessage;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerAdapter;

@SpringBootTest(
        classes = EmbeddedIndexTest.IndexOnly.class,
        properties = {
            "spring.autoconfigure.exclude=org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration",
            "jdocindex.directory=target/test-index"
        })
class MvcJsonCompatibilityTest {
    record Response(LocalDate validUntil, OffsetDateTime createdAt, JsonNode result) {}

    @Autowired RequestMappingHandlerAdapter adapter;
    @Autowired ObjectMapper mapper;

    @Test
    @SuppressWarnings("unchecked")
    void mvcAndModelClientRoundTripRecordsDatesAndJsonTrees() throws Exception {
        String payload = """
                {"validUntil":"2030-05-10","createdAt":"2030-01-01T08:00:00Z",
                 "result":{"choices":[{"message":{"content":"模拟回答"}}],"usage":{"total_tokens":31}}}
                """;
        var input = new MockHttpInputMessage(payload.getBytes(StandardCharsets.UTF_8));
        input.getHeaders().setContentType(APPLICATION_JSON);
        var converters = adapter.getMessageConverters();
        var reader = (HttpMessageConverter<Response>) converters.stream()
                .filter(c -> c.canRead(Response.class, APPLICATION_JSON)).findFirst().orElseThrow();
        var value = reader.read(Response.class, input);
        assertThat(value.validUntil()).isEqualTo(LocalDate.of(2030, 5, 10));
        assertThat(value.createdAt()).isEqualTo(OffsetDateTime.parse("2030-01-01T08:00:00Z"));
        assertThat(value.result().at("/choices/0/message/content").asText()).isEqualTo("模拟回答");
        var output = new MockHttpOutputMessage();
        var writer = (HttpMessageConverter<Response>) converters.stream()
                .filter(c -> c.canWrite(Response.class, APPLICATION_JSON)).findFirst().orElseThrow();
        writer.write(value, APPLICATION_JSON, output);
        assertThat(mapper.readTree(output.getBodyAsBytes())).isEqualTo(mapper.readTree(payload));
    }
}
