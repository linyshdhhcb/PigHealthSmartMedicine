package com.linyi.pighealth;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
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
class DashboardSummaryTest {
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate db;
    @Autowired ObjectMapper json;

    private FarmAccessTest client() {
        var client = new FarmAccessTest();
        client.mvc = mvc;
        client.db = db;
        client.json = json;
        return client;
    }

    @Test
    void currentQueueAndPeriodMetricsMatchVisibleDetails() throws Exception {
        var c = client();
        var f = c.fieldSetup();
        var claimed = c.claim(f);
        c.post(claimed + "/request-info", Map.of("reason", "missing"));
        c.token = f.worker();
        var reports = f.path() + "/incidents";
        c.send("POST", reports, f.report(), 201);
        var normal = f.report();
        normal.put("priority", "NORMAL");
        var withdrawn = c.send("POST", reports, normal, 201).get("id").asText();
        c.version = 1;
        c.post(reports + "/" + withdrawn + "/withdraw", Map.of("reason", "wrong pen"));
        String dashboard = f.path() + "/dashboard";
        for (var actor : List.of(f.owner(), f.worker(), f.vet())) {
            c.token = actor;
            String filter = "?houseId=" + f.house();
            var board = c.send("GET", dashboard + filter, null, 200);
            var queue = c.send("GET", f.path() + "/reports/incidents" + filter, null, 200);
            var intake = c.send("GET", f.path() + "/reports/acceptance" + filter, null, 200);
            var statuses = queue.get("items").findValuesAsText("status");
            long info = statuses.stream().filter("NEEDS_INFO"::equals).count();
            assertThat(board.at("/incidents/total").asLong()).isEqualTo(statuses.size() - info);
            assertThat(board.at("/incidents/unassigned").asLong())
                    .isEqualTo(statuses.stream().filter("UNASSIGNED"::equals).count());
            assertThat(board.at("/incidents/supplements").asLong()).isEqualTo(info);
            assertThat(intake.get("items").findValuesAsText("id")).doesNotContain(withdrawn);
            assertThat(board.at("/acceptance/total").asLong()).isOne();
            assertThat(board.at("/acceptance/pending").asLong()).isEqualTo(intake.get("total").asLong() - 1);
            var accepted = intake.get("items").findValues("seconds").stream()
                    .filter(value -> value.isNumber()).findFirst().orElseThrow();
            assertThat(board.at("/acceptance/median").asDouble()).isEqualTo(accepted.asDouble());
            if (actor.equals(f.owner())) {
                assertThat(info).isOne();
                assertThat(statuses).hasSize(2);
                assertThat(intake.get("total").asInt()).isEqualTo(2);
            }
            var tomorrow = LocalDate.parse(board.get("to").asText()).plusDays(1);
            var future = c.send("GET", dashboard + filter + "&from=" + tomorrow + "&to=" + tomorrow, null, 200);
            assertThat(future.get("incidents")).isEqualTo(board.get("incidents"));
            assertThat(future.at("/acceptance/total").asInt()).isZero();
            assertThat(future.at("/acceptance/pending").asInt()).isZero();
            assertThat(future.at("/acceptance/median").isNull()).isTrue();
        }
        c.token = f.owner();
        var other = c.post(f.path() + "/houses", Map.of("code", "B", "name", "other")).asText();
        var empty = c.send("GET", dashboard + "?houseId=" + other, null, 200);
        assertThat(empty.at("/incidents/total").asInt()).isZero();
        assertThat(empty.at("/acceptance/median").isNull()).isTrue();
        c.token = f.worker();
        c.send("GET", dashboard + "?houseId=" + other, null, 404);
        c.send("GET", "/farms/" + UUID.randomUUID() + "/dashboard", null, 404);
    }

    @Test
    void skipIneligibleVetQueueBeforeApplyingPageLimitAndRejectInvisibleCursor() throws Exception {
        var c = client();
        var f = c.fieldSetup();
        var now = OffsetDateTime.now();
        c.token = f.owner();
        c.post(f.path() + "/vet-shifts", Map.of("memberId", f.vetId(), "startsAt", now.minusHours(1).toString(),
                "endsAt", now.plusHours(1).toString()));
        String jobs = f.path() + "/work-items";
        for (int i = 0; i < 2; i++) {
            var id = c.post(jobs, Map.of("memberId", f.workerId(), "penId", f.pen(), "role", "WORKER",
                    "priority", "NORMAL", "title", "duty " + i, "dueAt", now.plusHours(2).toString())).asText();
            db.update("update work_item set created_at=now()-? * interval '1 day' where id=?::uuid", i+1, id);
        }
        c.token = f.worker();
        c.send("POST", f.path() + "/incidents", f.report(), 201);
        c.send("POST", f.path() + "/incidents", f.report(), 201);
        var query = jobs + "?status=PENDING&limit=1";
        var first = c.send("GET", query, null, 200);
        assertThat(first.at("/items/0/title").asText()).isEqualTo("duty 0");
        assertThat(first.get("hasMore").asBoolean()).isTrue();
        var next = c.send("GET", query + "&cursor=" + first.get("nextCursor").asText(), null, 200);
        assertThat(next.at("/items/0/title").asText()).isEqualTo("duty 1");
        assertThat(next.get("hasMore").asBoolean()).isFalse();
        var tasks = c.send("GET", f.path() + "/dashboard", null, 200).at("/tasks/items");
        assertThat(tasks.findValuesAsText("title")).containsExactly("duty 0", "duty 1");
        assertThat(c.send("GET", query + "&dueBefore=2001-01-01T00:00:00Z", null, 200).get("items").size()).isZero();
        c.token = f.vet();
        var shared = c.send("GET", query, null, 200);
        assertThat(shared.at("/items/0/kind").asText()).isEqualTo("INCIDENT");
        c.token = f.worker();
        var denied = c.send("GET", query + "&cursor=" + shared.at("/items/0/id").asText(), null, 200);
        assertThat(denied.get("items").size()).isZero();
    }
}
