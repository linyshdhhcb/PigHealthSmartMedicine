package com.linyi.pighealth;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.OffsetDateTime;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest(properties = "jdocindex.directory=target/coordination-test-index")
@Transactional
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "PIGHEALTH_DB_TEST", matches = "true")
class InboxCountsTest {
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate db;
    @Autowired ObjectMapper json;

    private JsonNode checkCounts(FarmAccessTest client, String path) throws Exception {
        var pending = client.send("GET", path + "/work-items?status=PENDING&limit=100", null, 200);
        var unread = client.send("GET", path + "/notifications?status=UNREAD&limit=100", null, 200);
        assertThat(pending.path("hasMore").asBoolean()).isFalse();
        assertThat(unread.path("hasMore").asBoolean()).isFalse();
        var counts = client.send("GET", path + "/inbox-counts", null, 200);
        assertThat(counts.get("pending").asInt()).isEqualTo(pending.get("items").size());
        assertThat(counts.get("unread").asInt()).isEqualTo(unread.get("items").size());
        return counts;
    }

    @Test
    void badgesMatchVisibleWorkAndUnreadEventsAcrossTriageAndClosure() throws Exception {
        var client = new FarmAccessTest();
        client.mvc = mvc;
        client.db = db;
        client.json = json;
        var f = client.fieldSetup();
        var now = OffsetDateTime.now();
        client.post(f.path() + "/vet-shifts", Map.of("memberId", f.vetId(),
                "startsAt", now.minusHours(1).toString(), "endsAt", now.plusHours(1).toString()));
        client.token = f.worker();
        client.send("GET", "/farms/" + UUID.randomUUID() + "/inbox-counts", null, 404);
        var id = client.send("POST", f.path() + "/incidents", f.report(), 201).get("id").asText();
        var incident = f.path() + "/incidents/" + id;
        client.token = f.vet();
        assertThat(checkCounts(client, f.path()).get("pending").asInt()).isPositive();
        client.token = f.owner();
        checkCounts(client, f.path());
        client.token = f.vet();
        client.version = 1;
        client.post(incident + "/claim", Map.of());
        client.version = 2;
        client.post(incident + "/request-info", Map.of("reason", "missing"));

        client.token = f.worker();
        var before = checkCounts(client, f.path());
        assertThat(before.get("pending").asInt()).isOne();
        assertThat(before.get("unread").asInt()).isGreaterThanOrEqualTo(2);
        client.version = 3;
        client.post(incident + "/supplements", Map.of("description", "returned"));
        var closed = checkCounts(client, f.path());
        assertThat(closed.get("pending").asInt()).isZero();
        assertThat(closed.get("unread").asInt()).isPositive();
        var unread = client.send("GET", f.path() + "/notifications?status=UNREAD", null, 200);
        client.send("PUT", f.path() + "/notifications/" + unread.at("/items/0/id").asText() + "/read", null, 200);
        assertThat(checkCounts(client, f.path()).get("unread").asInt())
                .isEqualTo(closed.get("unread").asInt() - 1);
        client.token = f.vet();
        checkCounts(client, f.path());
    }
}
