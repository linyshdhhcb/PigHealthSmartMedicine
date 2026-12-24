package com.linyi.pighealth;

import com.linyi.pighealth.knowledge.DocumentProcessingService;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(classes = EmbeddedIndexTest.IndexOnly.class, properties = {
    "spring.autoconfigure.exclude=org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration",
    "jdocindex.directory=target/test-index"
})
class EmbeddedIndexTest {
    @org.springframework.boot.autoconfigure.EnableAutoConfiguration
    @org.springframework.context.annotation.ComponentScan(basePackageClasses = DocumentProcessingService.class)
    static class IndexOnly {}

    @Autowired
    DocumentProcessingService documents;

    @Test
    void preparesReviewArtifacts(@TempDir Path root) throws Exception {
        Path input = Files.writeString(root.resolve("sample.txt"), "PigHealth document test 0102.");
        Path output = documents.process(input, root.resolve("output")).get(30, TimeUnit.SECONDS);
        assertThat(Files.readString(output.resolve("document.md"))).contains("0102");
        assertThat(output.resolve("quality-report.json")).isRegularFile();
    }
}
