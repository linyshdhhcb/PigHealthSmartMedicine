package com.linyi.pighealth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.fasterxml.jackson.databind.ObjectMapper;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

import java.time.OffsetDateTime;
import java.util.*;
import java.util.concurrent.*;

// Separate request threads must see committed fixtures. Run only in an isolated QA database.
@SpringBootTest(properties = "jdocindex.directory=target/race-test-index")
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "PIGHEALTH_DB_TEST", matches = "true")
class ConcurrentClaimIT {
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate db;
    @Autowired ObjectMapper mapper;

    private org.springframework.mock.web.MockHttpServletResponse claim(
            String token, String path, CyclicBarrier start) throws Exception {
        start.await(10, TimeUnit.SECONDS);
        return mvc.perform(
                        post("/api/v1" + path + "/claim")
                                .header("Authorization", "Bearer " + token)
                                .header("X-Context-Version", 2)
                                .header("Idempotency-Key", UUID.randomUUID().toString())
                                .header("If-Match", "\"1\"")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{}"))
                .andReturn()
                .getResponse();
    }

    private int correct(String token, String path, String key, int count, CyclicBarrier start)
            throws Exception {
        start.await(10, TimeUnit.SECONDS);
        return mvc.perform(
                        post("/api/v1" + path)
                                .header("Authorization", "Bearer " + token)
                                .header("X-Context-Version", 2)
                                .header("Idempotency-Key", key)
                                .header("If-Match", "\"1\"")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        mapper.writeValueAsBytes(
                                                Map.of("count", count, "reason", "counted"))))
                .andReturn()
                .getResponse()
                .getStatus();
    }

    @Test
    void competingManagerSessionsCorrectOnce() throws Exception {
        assertThat(db.queryForObject("select current_database()", String.class))
                .startsWith("muzhi_qa_race_");
        var c = new FarmAccessTest();
        c.mvc = mvc;
        c.db = db;
        c.json = mapper;
        var f = c.fieldSetup();
        var other = c.sign("owner");
        c.select(f.farm());
        var stock = f.path() + "/stock-events";
        var id = c.send("GET", stock, null, 200).at("/0/id").asText();
        var path = stock + "/" + id + "/corrections";
        var start = new CyclicBarrier(2);
        String left = UUID.randomUUID().toString(), right = UUID.randomUUID().toString();
        try (var pool = Executors.newFixedThreadPool(2)) {
            var a = pool.submit(() -> correct(f.owner(), path, left, 17, start));
            var b = pool.submit(() -> correct(other, path, right, 18, start));
            var results = List.of(a.get(20, TimeUnit.SECONDS), b.get(20, TimeUnit.SECONDS));
            assertThat(results).containsExactlyInAnyOrder(200, 412);
            boolean first = results.getFirst() == 200;
            int count = first ? 17 : 18;
            c.token = first ? f.owner() : other;
            c.key = first ? left : right;
            var receipt = c.post(path, Map.of("count", count, "reason", "counted"));
            assertThat(
                            db.queryForList(
                                    "select id::text from stock_event where corrects_id=?::uuid",
                                    String.class,
                                    id))
                    .containsExactly(receipt.asText());
            assertThat(
                            db.queryForList(
                                    "select head_count from batch_balance where farm_id=?::uuid and"
                                        + " location_version=2",
                                    Integer.class,
                                    f.farm()))
                    .containsExactly(count);
        }
    }

    @Test
    void onlyOneVetMayClaimOfflineReplay() throws Exception {
        assertThat(db.queryForObject("select current_database()", String.class))
                .startsWith("muzhi_qa_race_");
        var c = new FarmAccessTest();
        c.mvc = mvc;
        c.db = db;
        c.json = mapper;
        var f = c.fieldSetup();
        db.update(
                "insert into account(login_norm,password_hash,admin) select ?,password_hash,false"
                        + " from account where login_norm=?",
                "expert" + c.suffix,
                "staff" + c.suffix);
        var invite =
                c.post(
                        f.path() + "/invitations",
                        Map.of(
                                "targetIdentity",
                                "expert" + c.suffix,
                                "vetVerified",
                                true,
                                "bindings",
                                List.of(Map.of("role", "VET", "houseId", f.house()))));
        String expert = c.sign("expert");
        c.accept(invite);
        c.select(f.farm());
        c.token = f.owner();
        var now = OffsetDateTime.now();
        var second =
                db.queryForObject(
                        "select m.id from membership m join account a on a.id=m.account_id where"
                                + " a.login_norm=? and m.farm_id=?::uuid",
                        UUID.class,
                        "expert" + c.suffix,
                        f.farm());
        for (var member : List.of(UUID.fromString(f.vetId()), second))
            c.post(
                    f.path() + "/vet-shifts",
                    Map.of(
                            "memberId",
                            member,
                            "startsAt",
                            now.minusHours(1).toString(),
                            "endsAt",
                            now.plusHours(1).toString()));
        c.token = f.worker();
        var report = f.report();
        String incidents = f.path() + "/incidents";
        var id = c.send("POST", incidents, report, 201).get("id").asText();
        assertThat(c.send("POST", incidents, report, 201).get("id").asText()).isEqualTo(id);
        assertThat(
                        db.queryForObject(
                                "select count(*) from incident where farm_id=?::uuid",
                                Integer.class,
                                f.farm()))
                .isOne();
        String path = incidents + "/" + id;
        for (String vet : List.of(f.vet(), expert)) {
            c.token = vet;
            c.send("GET", path, null, 200);
        }
        var start = new CyclicBarrier(2);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var a = pool.submit(() -> claim(f.vet(), path, start));
            var b = pool.submit(() -> claim(expert, path, start));
            var results = List.of(a.get(20, TimeUnit.SECONDS), b.get(20, TimeUnit.SECONDS));
            assertThat(results).extracting(r -> r.getStatus()).containsExactlyInAnyOrder(200, 412);
            boolean first = results.getFirst().getStatus() == 200;
            String winner = (first ? "admin" : "expert") + c.suffix;
            var conflict = mapper.readTree(results.get(first ? 1 : 0).getContentAsByteArray());
            assertThat(conflict.path("code").asText()).isEqualTo("TRIAGE_CLAIMED");
            assertThat(conflict.path("vet").asText()).isEqualTo(winner);
            c.token = first ? expert : f.vet();
            c.send("GET", path, null, 404);
            c.version = 2;
            assertThat(c.send("POST", path + "/claim", Map.of(), 404).has("vet")).isFalse();
            c.version = 1;
            db.update(
                    "update vet_shift set status='CANCELLED',row_version=row_version+1 where"
                            + " farm_id=?::uuid and member_id=?::uuid",
                    f.farm(),
                    first ? second : UUID.fromString(f.vetId()));
            assertThat(c.send("POST", path + "/claim", Map.of(), 404).has("vet")).isFalse();
            c.token = f.worker();
            assertThat(c.send("POST", path + "/claim", Map.of(), 404).has("vet")).isFalse();
            assertThat(
                            db.queryForList(
                                    "select a.login_norm from incident_event e join account a on"
                                            + " a.id=e.actor_id where e.action='CLAIM' and"
                                            + " e.incident_id=?::uuid",
                                    String.class,
                                    id))
                    .containsExactly(winner);
            assertThat(
                            db.queryForObject(
                                    "select count(*) from audit_event where action=? and"
                                            + " outcome='SUCCESS'",
                                    Integer.class,
                                    "POST /api/v1" + path + "/claim"))
                    .isOne();
        }
    }
}
