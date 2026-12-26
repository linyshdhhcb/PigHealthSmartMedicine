package com.linyi.pighealth;

import static org.assertj.core.api.Assertions.assertThat;

import com.linyi.pighealth.knowledge.model.ReviewArtifacts;
import com.linyi.pighealth.knowledge.service.DocumentProcessingService;
import com.linyi.pighealth.knowledge.storage.KnowledgeStorage;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;

@SpringBootTest(
        classes = EmbeddedIndexTest.IndexOnly.class,
        properties = {
            "spring.autoconfigure.exclude=org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration",
            "jdocindex.directory=target/test-index"
        })
class EmbeddedIndexTest {
    @org.springframework.boot.autoconfigure.EnableAutoConfiguration
    @org.springframework.context.annotation.Import({
        DocumentProcessingService.class,
        com.linyi.pighealth.knowledge.config.IndexConfiguration.class
    })
    static class IndexOnly {}

    @Autowired DocumentProcessingService documents;

    @Test
    void preparesReviewArtifacts(@TempDir Path root) throws Exception {
        Path input = Files.writeString(root.resolve("sample.txt"), "PigHealth document test 0102.");
        Path output = documents.process(input, root.resolve("output")).get(30, TimeUnit.SECONDS);
        assertThat(Files.readString(output.resolve("document.md"))).contains("0102");
        assertThat(output.resolve("quality-report.json")).isRegularFile();
        var mapper = new com.fasterxml.jackson.databind.ObjectMapper();
        var validated = ReviewArtifacts.load(mapper, root.resolve("output"), output,
                KnowledgeStorage.digest(Files.readAllBytes(input)));
        assertThat(validated.chunks()).hasSize(1);
        var manifest = mapper.readTree(Files.readString(output.resolve("manifest.json")));
        var report = mapper.readTree(Files.readString(output.resolve("quality-report.json")));
        var chunk = mapper.readTree(Files.readAllLines(output.resolve("chunks.jsonl")).getFirst());
        assertThat(report.path("inputSha256").asText())
                .isEqualTo(manifest.path("inputSha256").asText());
        assertThat(chunk.path("id").asText()).isEqualTo(manifest.at("/chunks/0/chunkId").asText());
        assertThat(chunk.at("/sourceRanges/0/markdownEnd").asInt()).isEqualTo(29);
    }
}
