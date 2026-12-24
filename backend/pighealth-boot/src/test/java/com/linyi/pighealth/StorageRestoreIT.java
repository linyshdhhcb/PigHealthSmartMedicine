package com.linyi.pighealth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;

import com.fasterxml.jackson.databind.ObjectMapper;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;

import java.util.*;

@SpringBootTest(properties = "jdocindex.directory=target/scope-test-index")
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "PIGHEALTH_INGEST_TEST", matches = "true")
class StorageRestoreIT {
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate db;
    @Autowired ObjectMapper mapper;

    @Test
    void committedOriginalsAndReportCanBeRead() throws Exception {
        assertThat(db.queryForObject("select current_database()", String.class))
                .startsWith("muzhi_qa_race_");
        var c = new FarmAccessTest();
        c.mvc = mvc;
        c.db = db;
        c.json = mapper;
        var f = c.fieldSetup();
        var admin = c.sign("admin");
        var audit =
                "/platform/exports/"
                        + c.post(
                                        "/platform/exports",
                                        Map.of("audit", Map.of("actor", "admin" + c.suffix)))
                                .asText();
        c.post(audit + "/generate", Map.of());
        assertThat(c.reportCsv(audit)).contains("UTC", "SUCCESS").doesNotContain(c.suffix);
        for (var base : List.of("/platform", f.path())) {
            boolean global = base.equals("/platform");
            var original =
                    (global ? "public fixture" : "farm fixture")
                            .getBytes(java.nio.charset.StandardCharsets.UTF_8);
            String token = global ? admin : f.owner();
            int epoch = global ? 1 : 2;
            var uploaded =
                    mvc.perform(
                                    multipart("/api/v1" + base + "/files")
                                            .file(
                                                    new MockMultipartFile(
                                                            "file",
                                                            "restore.txt",
                                                            "text/plain",
                                                            original))
                                            .param("knowledge", "true")
                                            .header("Authorization", "Bearer " + token)
                                            .header("X-Context-Version", epoch)
                                            .header(
                                                    "Idempotency-Key",
                                                    UUID.randomUUID().toString()))
                            .andReturn()
                            .getResponse();
            assertThat(uploaded.getStatus()).isEqualTo(200);
            var id = mapper.readTree(uploaded.getContentAsByteArray()).get("id").asText();
            var downloaded =
                    mvc.perform(
                                    get("/api/v1" + base + "/knowledge-files/" + id + "/content")
                                            .header("Authorization", "Bearer " + token)
                                            .header("X-Context-Version", epoch))
                            .andReturn()
                            .getResponse();
            assertThat(downloaded.getStatus()).isEqualTo(200);
            assertThat(downloaded.getContentAsByteArray()).isEqualTo(original);
        }
    }
}
