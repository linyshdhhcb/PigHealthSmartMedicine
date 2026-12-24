package com.linyi.pighealth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;

import com.fasterxml.jackson.databind.ObjectMapper;

import io.minio.MinioClient;
import io.minio.PutObjectArgs;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

import java.util.*;

@SpringBootTest(properties = "jdocindex.directory=target/scope-test-index")
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "PIGHEALTH_INGEST_TEST", matches = "true")
class CrossFarmIT {
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate db;
    @Autowired ObjectMapper mapper;

    @Value("${MINIO_ENDPOINT}")
    String endpoint;

    @Value("${MINIO_BUCKET:muzhi-health}")
    String bucket;

    @Value("${MINIO_USER:pighealth}")
    String user;

    @Value("${MINIO_PASSWORD}")
    String password;

    private void replaceTestImage(MinioClient client, String key, byte[] content) throws Exception {
        client.putObject(
                PutObjectArgs.builder().bucket(bucket).object(key).stream(
                                new java.io.ByteArrayInputStream(content), content.length, -1)
                        .contentType("image/png")
                        .build());
    }

    @Test
    void sameVetCannotReplayAfterSwitch() throws Exception {
        assertThat(db.queryForObject("select current_database()", String.class))
                .startsWith("muzhi_qa_race_");
        var c = new FarmAccessTest();
        c.mvc = mvc;
        c.db = db;
        c.json = mapper;
        var f = c.fieldSetup();
        var tiny =
                Base64.getDecoder()
                        .decode(
                                "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII=");
        var upload =
                mvc.perform(
                                multipart("/api/v1" + f.path() + "/files")
                                        .file("file", tiny)
                                        .header("Authorization", "Bearer " + f.worker())
                                        .header("X-Context-Version", 2)
                                        .header("Idempotency-Key", UUID.randomUUID().toString()))
                        .andReturn()
                        .getResponse();
        assertThat(upload.getStatus()).isEqualTo(200);
        String fileId = mapper.readTree(upload.getContentAsByteArray()).get("id").asText();
        var report = f.report();
        report.put("attachmentIds", List.of(fileId));
        c.token = f.worker();
        String incidents = f.path() + "/incidents";
        var path = incidents + "/" + c.send("POST", incidents, report, 201).get("id").asText();
        c.token = f.owner();
        c.post(path + "/assign", Map.of("memberId", f.vetId(), "reason", "dispatch"));
        c.token = f.vet();
        c.version = 2;
        c.post(path + "/claim", Map.of());
        c.version = 3;
        c.post(path + "/open-case", Map.of("reason", "fixture"));
        String caseId = c.send("GET", f.path() + "/casebook", null, 200).get(0).get("id").asText();
        String thread =
                c.post(f.path() + "/conversations", Map.of("title", "private A", "caseId", caseId))
                        .asText();
        String download = "/files/" + fileId + "/content";
        var response =
                mvc.perform(
                                get("/api/v1" + f.path() + download)
                                        .header("Authorization", "Bearer " + f.vet())
                                        .header("X-Context-Version", 2))
                        .andReturn()
                        .getResponse();
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentAsByteArray()).isEqualTo(tiny);
        String key = "incidents/" + f.farm() + "/" + fileId;
        var altered = tiny.clone();
        altered[altered.length - 1] ^= 1;
        try (var client =
                MinioClient.builder().endpoint(endpoint).credentials(user, password).build()) {
            try {
                for (var invalid :
                        List.of(
                                altered,
                                Arrays.copyOf(tiny, tiny.length - 1),
                                Arrays.copyOf(tiny, tiny.length + 1))) {
                    replaceTestImage(client, key, invalid);
                    assertThat(c.send("GET", f.path() + download, null, 409).path("code").asText())
                            .isEqualTo("DIGEST_MISMATCH");
                }
            } finally {
                replaceTestImage(client, key, tiny);
            }
        }
        var restored =
                mvc.perform(
                                get("/api/v1" + f.path() + download)
                                        .header("Authorization", "Bearer " + f.vet())
                                        .header("X-Context-Version", 2))
                        .andReturn()
                        .getResponse();
        assertThat(restored.getContentAsByteArray()).isEqualTo(tiny);
        var resources = List.of("/cases/" + caseId, "/conversations/" + thread + "/messages");
        for (var resource : resources) c.send("GET", f.path() + resource, null, 200);
        c.send("PUT", "/me/context", Map.of("contextVersion", 2), 200);
        c.epoch = 3;
        for (var resource : resources) c.send("GET", f.path() + resource, null, 404);
        c.send("GET", f.path() + download, null, 404);
        var second = c.register("B");
        String farmB = second.get("id").asText(), base = "/farms/" + farmB;
        c.token = f.owner();
        c.epoch = 2;
        c.version = 1;
        c.accept(second);
        c.select(farmB);
        var house = c.post(base + "/houses", Map.of("code", "H", "name", "house")).asText();
        var invite =
                c.post(
                        base + "/invitations",
                        Map.of(
                                "targetIdentity",
                                "admin" + c.suffix,
                                "bindings",
                                List.of(Map.of("role", "VET", "houseId", house))));
        c.token = f.vet();
        c.accept(invite);
        c.select(farmB);
        c.send("GET", base + "/dashboard", null, 200);
        for (String resource :
                List.of(download, "/cases/" + caseId, "/conversations/" + thread + "/messages")) {
            c.send("GET", f.path() + resource, null, 404);
            c.send("GET", base + resource, null, 404);
        }
        assertThat(c.send("GET", base + "/conversations", null, 200).toString())
                .doesNotContain(thread, "private A");
        c.select(f.farm());
        c.send("GET", f.path() + resources.getLast(), null, 200);
        c.epoch = 2;
        c.send("GET", f.path() + download, null, 409);
    }
}
