package com.linyi.pighealth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;

// Multiple connections need committed fixtures. Never run against the shared development database.
@SpringBootTest(properties = "jdocindex.directory=target/race-test-index")
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "PIGHEALTH_DB_TEST", matches = "true")
class ClaimReplayIT {
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate db;
    @Autowired ObjectMapper json;

    @Test
    void concurrentRetriesShareOnlyTheWinningActorsReceipt() throws Exception {
        assertThat(db.queryForObject("select current_database()", String.class)).startsWith("muzhi_qa_race_");
        var c = new FarmAccessTest();
        c.mvc = mvc;
        c.db = db;
        c.json = json;
        var f = c.fieldSetup();
        String second = "second" + c.suffix;
        db.update("""
                insert into account(login_norm,password_hash)
                select ?,password_hash from account where login_norm=?
                """, second, "staff" + c.suffix);
        var invite = c.post(f.path() + "/invitations", Map.of(
                "targetIdentity", second, "vetVerified", true,
                "bindings", List.of(Map.of("role", "VET", "houseId", f.house()))));
        String otherToken = c.sign("second");
        c.accept(invite);
        c.select(f.farm());
        c.token = f.owner();
        var otherMember = db.queryForObject("""
                select m.id from membership m join account a on a.id=m.account_id
                where a.login_norm=? and m.farm_id=?::uuid
                """, UUID.class, second, f.farm());
        var now = OffsetDateTime.now();
        for (var member : List.of(UUID.fromString(f.vetId()), otherMember)) {
            c.post(f.path() + "/vet-shifts", Map.of("memberId", member,
                    "startsAt", now.minusHours(1).toString(), "endsAt", now.plusHours(1).toString()));
        }
        c.token = f.worker();
        String incidents = f.path() + "/incidents";
        var report = f.report();
        report.put("priority", "NORMAL");
        var incident = UUID.fromString(c.send("POST", incidents, report, 201).get("id").asText());
        var untouched = UUID.fromString(c.send("POST", incidents, f.report(), 201).get("id").asText());
        String target = incidents + "/" + incident;
        String path = target + "/claim";
        var vets = List.of(f.vet(), otherToken);
        var logins = List.of("admin" + c.suffix, second);
        // Both actors intentionally choose the same key. A key alone must not grant a replay.
        UUID key = UUID.randomUUID();
        var gate = new CyclicBarrier(6);
        var responses = new ArrayList<MockHttpServletResponse>();
        try (var pool = Executors.newFixedThreadPool(gate.getParties())) {
            var calls = new ArrayList<Future<MockHttpServletResponse>>();
            for (int i = 0; i < gate.getParties(); i++) {
                var token = vets.get(i % 2);
                calls.add(pool.submit(() -> {
                    gate.await(10, TimeUnit.SECONDS);
                    return mvc.perform(post("/api/v1" + path)
                                    .header("Authorization", "Bearer " + token)
                                    .header("X-Context-Version", 2)
                                    .header("Idempotency-Key", key.toString())
                                    .header("If-Match", "\"1\"")
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content("{}"))
                            .andReturn().getResponse();
                }));
            }
            for (var call : calls) responses.add(call.get(25, TimeUnit.SECONDS));
        }
        var winner = db.queryForObject("""
                select a.login_norm from incident_event e join account a on a.id=e.actor_id
                where e.incident_id=? and e.action='CLAIM'
                """, String.class, incident);
        int won = logins.indexOf(winner);
        assertThat(won).isIn(0, 1);
        for (int i = 0; i < responses.size(); i++) {
            var response = responses.get(i);
            var body = json.readTree(response.getContentAsByteArray());
            if (i % 2 == won) {
                assertThat(response.getStatus()).isEqualTo(200);
                assertThat(body.asText()).isEqualTo(incident.toString());
            } else {
                assertThat(response.getStatus()).isEqualTo(412);
                assertThat(body.path("code").asText()).isEqualTo("TRIAGE_CLAIMED");
                assertThat(body.path("vet").asText()).isEqualTo(winner);
                assertThat(db.queryForObject("""
                        select count(*) from audit_event e join account a on a.id=e.actor
                        where e.request_id=?::uuid and a.login_norm=? and e.farm_id=?::uuid
                          and e.outcome='FAILED' and e.reason='TRIAGE_CLAIMED'
                        """, Integer.class, body.path("requestId").asText(), logins.get(1 - won), f.farm())).isOne();
            }
        }

        c.token = vets.get(won);
        c.version = 1;
        c.key = key.toString();
        assertThat(c.post(path, Map.of()).asText()).isEqualTo(incident.toString());
        assertThat(c.send("POST", path, Map.of("reason", "different"), 409).path("code").asText())
                .isEqualTo("KEY_REUSED");
        assertThat(c.send("POST", incidents + "/" + untouched + "/claim", Map.of(), 409)
                .path("code").asText()).isEqualTo("KEY_REUSED");
        c.key = null;
        assertThat(c.send("POST", path, Map.of(), 412).path("code").asText()).isEqualTo("VERSION_MISMATCH");
        c.token = vets.get(1 - won);
        c.version = 2;
        c.send("GET", target, null, 404);
        assertThat(c.send("POST", path, Map.of(), 404).has("vet")).isFalse();

        assertThat(db.queryForList("""
                select a.login_norm from command_receipt r join account a on a.id=r.actor
                where r.key=? and r.subject=? and r.farm_id=?::uuid
                """, String.class, key, incident, f.farm())).containsExactly(winner);
        assertThat(db.queryForList("""
                select a.login_norm from audit_event e join account a on a.id=e.actor
                where e.action=? and e.outcome='SUCCESS' and e.subject=? and e.farm_id=?::uuid
                """, String.class, "POST /api/v1" + path, incident, f.farm())).containsExactly(winner);
        assertThat(db.queryForObject("""
                select count(*) from triage_source t join account a on a.id=t.assignee
                where t.id=? and t.progress='IN_TRIAGE' and t.first_accepted_at is not null
                  and t.row_version=2 and t.queue is null and a.login_norm=?
                """, Integer.class, incident, winner)).isOne();
        assertThat(db.queryForList("""
                select n.event||':'||a.login_norm from notification n join work_item w on w.id=n.work_id
                join account a on a.id=n.recipient where w.kind='INCIDENT' and w.source_id=?
                  and n.round_no=w.round_no and w.round_no=2
                """, String.class, incident)).containsExactlyInAnyOrder(
                        "REASSIGNED:" + winner, "TRIAGE_CLAIM:staff" + c.suffix);
        assertThat(db.queryForObject("""
                select count(*) from triage_source where id=? and progress='WAITING' and row_version=1
                  and first_accepted_at is null and assignee is null and queue='VET'
                """, Integer.class, untouched)).isOne();

        // The right to see the winner lasts for exactly one version. A later
        // workflow action must invalidate the conflict even while both vets are on call.
        c.token = vets.get(won);
        c.post(target + "/request-info", Map.of("reason", "need details"));
        c.token = vets.get(1 - won);
        c.version = 1;
        var expired = c.send("POST", path, Map.of(), 404);
        assertThat(expired.path("code").asText()).isEqualTo("NOT_FOUND");
        assertThat(expired.has("vet")).isFalse();
    }
}
