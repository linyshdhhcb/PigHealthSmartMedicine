package com.linyi.pighealth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.linyi.pighealth.system.integration.WechatGateway;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.TimeUnit;

@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"server.address=127.0.0.1", "jdocindex.directory=target/mobile-replay-index"})
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "PIGHEALTH_INGEST_TEST", matches = "true")
class MobileReplayIT {
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate db;
    @Autowired ObjectMapper json;
    @MockitoBean WechatGateway gateway;
    @LocalServerPort int port;

    @Test
    void mobileRecoversCommittedWrites() throws Exception {
        assertThat(db.queryForObject("select current_database()", String.class))
                .startsWith("muzhi_qa_race_");
        var c = new FarmAccessTest();
        c.mvc = mvc;
        c.db = db;
        c.json = json;
        var f = c.fieldSetup();
        String code = UUID.randomUUID().toString();
        when(gateway.exchange(code))
                .thenReturn(new WechatGateway.Subject("mobile-test", UUID.randomUUID().toString()));
        var root = Path.of("..", "..", "miniapp").toAbsolutePath().normalize();
        var child =
                new ProcessBuilder("node", "tests/mobile-replay.mjs")
                        .directory(root.toFile())
                        .redirectError(ProcessBuilder.Redirect.INHERIT);
        child.environment()
                .keySet()
                .removeIf(
                        k ->
                                !Set.of(
                                                "PATH",
                                                "SYSTEMROOT",
                                                "TEMP",
                                                "TMP",
                                                "USERPROFILE",
                                                "LOCALAPPDATA",
                                                "APPDATA",
                                                "PATHEXT",
                                                "COMSPEC")
                                        .contains(k.toUpperCase(Locale.ROOT)));
        var process = child.start();
        try {
            try (var input = process.getOutputStream()) {
                json.writeValue(
                        input,
                        Map.of(
                                "port",
                                port,
                                "farm",
                                f.farm(),
                                "login",
                                "staff" + c.suffix,
                                "password",
                                c.password,
                                "web",
                                Map.of(
                                        "manager",
                                        f.owner(),
                                        "vet",
                                        f.vet(),
                                        "vetId",
                                        f.vetId(),
                                        "workerId",
                                        f.workerId()),
                                "code",
                                code));
            }
            assertThat(process.waitFor(45, TimeUnit.SECONDS)).isTrue();
            assertThat(process.exitValue()).isZero();
            var result = json.readTree(process.getInputStream());
            var id = UUID.fromString(result.path("id").asText());
            c.token = f.worker();
            c.epoch = 2;
            var list = c.send("GET", f.path() + "/incidents", null, 200);
            assertThat(list.size()).isOne();
            assertThat(list.at("/0/id").asText()).isEqualTo(id.toString());
            var detail = c.send("GET", f.path() + "/incidents/" + id, null, 200);
            assertThat(detail.at("/files/0/id").asText())
                    .isEqualTo(result.get("attachment").asText());
            assertThat(detail.path("supplements").size()).isOne();
            assertThat(detail.at("/supplements/0/description").asText())
                    .isEqualTo("mobile follow-up");
            c.token = f.owner();
            c.send("GET", f.path() + "/submissions/" + result.get("event").asText(), null, 404);
            c.send(
                    "GET",
                    f.path() + "/command-receipts/" + result.get("command").asText(),
                    null,
                    404);
        } finally {
            if (process.isAlive()) process.destroyForcibly();
        }
    }
}
