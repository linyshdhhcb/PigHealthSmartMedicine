package com.linyi.pighealth;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest(properties = "jdocindex.directory=target/coordination-test-index")
@Transactional
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "PIGHEALTH_DB_TEST", matches = "true")
class CaseReviewHandoverTest {
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate db;
    @Autowired ObjectMapper json;

    @Test
    void pendingReviewFollowsOwnerUntilAnsweredAndReopensOnlyWithANewClinicalRound() throws Exception {
        var c = new FarmAccessTest();
        c.mvc = mvc;
        c.json = json;
        c.db = db;
        var f = c.fieldSetup();
        db.update("insert into account(login_norm,password_hash,admin) select ?,password_hash,false"
                        + " from account where login_norm=?", "next" + c.suffix, "staff" + c.suffix);
        c.token = f.owner();
        var invite = c.post(f.path() + "/invitations", Map.of("targetIdentity", "next" + c.suffix,
                "vetVerified", true, "bindings", List.of(Map.of("role", "VET", "houseId", f.house()))));
        String successor = c.sign("next");
        c.accept(invite);
        c.select(f.farm());
        UUID member = db.queryForObject("select member_id from duty_candidate where farm_id=?::uuid"
                + " and login_norm=? and pen_id=?::uuid", UUID.class, f.farm(), "next" + c.suffix, f.pen());

        String incident = c.claim(f);
        c.post(incident + "/open-case", Map.of("reason", "review"));
        var row = db.queryForMap("select id,source_id,row_version from work_item where farm_id=?::uuid"
                + " and kind='CASE'", f.farm());
        String path = f.path() + "/cases/" + row.get("source_id");
        String item = f.path() + "/work-items/" + row.get("id");
        var reason = Map.of("reason", "check progress");
        c.token = f.owner();
        c.version = ((Number) row.get("row_version")).intValue();
        c.post(item + "/follow-up", reason);
        UUID original = currentMessage(row.get("id"), "FOLLOW_UP_REQUEST");
        String transfer = c.post(item + "/offer", Map.of("memberId", member, "reason", "shift")).asText();
        c.token = successor;
        c.post(f.path() + "/work-transfers/" + transfer + "/accept", Map.of());
        UUID pending = currentMessage(row.get("id"), "FOLLOW_UP_REQUEST");
        c.send("GET", f.path() + "/notifications/" + pending, null, 200);
        c.token = f.vet();
        c.send("GET", f.path() + "/notifications/" + original, null, 404);
        c.send("GET", f.path() + "/notifications/" + pending, null, 404);
        c.token = f.owner();
        c.version = workVersion(row.get("id"));
        c.send("POST", item + "/follow-up", reason, 409);

        c.token = successor;
        var details = c.send("GET", path, null, 200);
        c.version = details.path("rowVersion").asInt();
        c.post(path + "/notes", Map.of("kind", "CONFIRMATION", "body", "synthetic"));
        c.version++;
        var source = details.at("/sources/0");
        var now = OffsetDateTime.now();
        var plan = c.post(path + "/plans", Map.of("incidentId", source.get("id").asText(),
                "locationVersion", source.get("locationVersion").asLong(), "memberId", f.workerId(),
                "body", "observe", "feedbackRequired", "record", "dueAt", now.plusHours(2).toString(),
                "followUpDueAt", now.plusHours(5).toString(), "reason", "review"));
        int caseVersion = c.version + 1;
        c.version = 1;
        c.post(f.path() + "/plans/" + plan.asText() + "/sign", Map.of("caseVersion", caseVersion));
        assertThat(currentMessage(row.get("id"), "FOLLOW_UP_REQUEST")).isEqualTo(pending);
        c.token = f.worker();
        String task = f.path() + "/care-tasks/"
                + c.send("GET", f.path() + "/care-tasks", null, 200).at("/0/id").asText();
        c.post(task + "/start", Map.of());
        c.version++;
        c.post(task + "/executions", Map.of("actualTarget", "P", "completedItems", "check",
                "result", "done", "complete", true, "occurredAt", OffsetDateTime.now().toString()));
        c.token = successor;
        c.version = c.send("GET", path, null, 200).path("rowVersion").asInt();
        var review = Map.of("findings", "private findings", "remaining", "none",
                "nextSteps", "observe", "decision", "READY");
        c.token = f.vet();
        c.send("POST", path + "/follow-ups", review, 404);
        c.token = successor;
        c.post(path + "/follow-ups", review);
        int reviewed = c.version + 1;
        UUID receipt = currentMessage(row.get("id"), "FOLLOW_UP_RECORDED");
        c.token = f.owner();
        assertThat(c.send("GET", f.path() + "/notifications/" + receipt, null, 200).toString())
                .contains("FOLLOW_UP_RECORDED").doesNotContain("private findings");
        c.version = workVersion(row.get("id"));
        c.send("POST", item + "/follow-up", reason, 409);
        c.token = successor;
        c.version = reviewed;
        c.post(path + "/close", Map.of("summary", "summary", "conclusion", "closed"));
        c.version++;
        c.post(path + "/reopen", Map.of("reason", "new evidence"));
        c.token = f.owner();
        String title = "病例重新评估 · " + details.get("caseNo").asText();
        assertThat(db.queryForObject("select title from work_item where id=?", String.class, row.get("id")))
                .isEqualTo(title);
        assertThat(c.send("GET", item, null, 200).get("title").asText()).isEqualTo(title);
        // Reproduce the legacy title on this test's own work item. Reads must never rewrite it.
        assertThat(db.update("update work_item set title='病例重新评估' where id=?", row.get("id"))).isOne();
        var inbox = c.send("GET", f.path() + "/work-items?status=PENDING&limit=15", null, 200);
        assertThat(inbox.get("items").findValuesAsText("title")).contains(title);
        assertThat(c.send("GET", item, null, 200).get("title").asText()).isEqualTo(title);
        assertThat(db.queryForObject("select title from work_item where id=?", String.class, row.get("id")))
                .isEqualTo("病例重新评估");
        c.version = workVersion(row.get("id"));
        c.send("GET", f.path() + "/notifications/" + receipt, null, 404);
        c.post(item + "/follow-up", reason);
        assertThat(currentMessage(row.get("id"), "FOLLOW_UP_REQUEST")).isNotEqualTo(pending);
    }

    private int workVersion(Object work) {
        return db.queryForObject("select row_version from work_item where id=?", Integer.class, work);
    }

    private UUID currentMessage(Object work, String event) {
        return db.queryForObject("select n.id from notification n join work_item w on w.id=n.work_id"
                + " and w.round_no=n.round_no where w.id=? and n.event=?", UUID.class, work, event);
    }
}
