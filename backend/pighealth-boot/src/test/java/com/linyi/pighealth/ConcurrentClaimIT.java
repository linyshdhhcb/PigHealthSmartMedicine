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
    @Autowired com.linyi.pighealth.health.service.InspectionDispatch dispatch;

    @Test
    void medicineInventoryConcurrentIssue() throws Exception {
        assertThat(db.queryForObject("select current_database()",String.class)).startsWith("muzhi_qa_race_");
        var c = new FarmAccessTest();
        c.mvc=mvc;
        c.db=db;
        c.json=mapper;
        var f=c.fieldSetup();
        UUID medicine=c.inventoryMedicine(f);
        String path=f.path()+"/medicine-stock/lots";
        String lot=c.post(path,Map.of("medicineRevisionId",medicine,"lotNo","RACE-"+c.suffix,
                "unit","mL","quantity","10","reason","synthetic receipt")).asText();
        String first=f.owner();
        String second=c.sign("owner");
        c.select(f.farm());
        var start=new CyclicBarrier(2);
        var body=Map.of("kind","ISSUE","quantity","8","reason","synthetic concurrent issue");
        try(var pool=Executors.newFixedThreadPool(2)) {
            java.util.function.Function<String,Callable<Integer>> issue = token -> () -> {
                start.await(10,TimeUnit.SECONDS);
                return mvc.perform(post("/api/v1"+path+"/"+lot+"/events")
                        .header("Authorization","Bearer "+token)
                        .header("X-Context-Version",2)
                        .header("Idempotency-Key",UUID.randomUUID().toString())
                        .header("If-Match","\"1\"")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsBytes(body))).andReturn().getResponse().getStatus();
            };
            var a=pool.submit(issue.apply(first));
            var b=pool.submit(issue.apply(second));
            assertThat(List.of(a.get(20,TimeUnit.SECONDS),b.get(20,TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(200,412);
        }
        assertThat(db.queryForObject("select balance from medicine_stock_lot where id=?::uuid",
                java.math.BigDecimal.class,lot)).isEqualByComparingTo("2");
        assertThat(db.queryForObject("select count(*) from medicine_stock_event where lot_id=?::uuid",
                Integer.class,lot)).isEqualTo(2);
    }
    @Test
    void inspectionTickRacesRevision() throws Exception {
        assertThat(db.queryForObject("select current_database()", String.class))
                .startsWith("muzhi_qa_race_");
        var c = new FarmAccessTest();
        c.mvc = mvc;
        c.db = db;
        c.json = mapper;
        var f = c.fieldSetup();
        var path = f.path() + "/inspection-plans";
        var input =
                new HashMap<String, Object>(
                        Map.of(
                                "name",
                                "original",
                                "memberId",
                                f.workerId(),
                                "batchId",
                                f.batch(),
                                "penId",
                                f.pen(),
                                "deadlineMinutes",
                                30,
                                "cadenceDays",
                                1,
                                "checklist",
                                List.of("original"),
                                "firstAt",
                                OffsetDateTime.now().plusHours(1)));
        var plan = c.post(path, input).asText();
        var revision = path + "/" + plan + "/revisions";
        input.put("checklist", List.of("updated"));
        input.put("deadlineMinutes", 90);
        var body = Map.of("plan", input, "reason", "change");
        var key = UUID.randomUUID().toString();
        // Make the committed slot due without depending on a wall-clock sleep.
        db.update(
                "update inspection_plan set next_at=clock_timestamp()-interval '1 minute' where"
                    + " id=?::uuid",
                plan);
        var start = new CyclicBarrier(3);
        try (var pool = Executors.newFixedThreadPool(3)) {
            Callable<Void> tick =
                    () -> {
                        start.await(10, TimeUnit.SECONDS);
                        dispatch.tick();
                        return null;
                    };
            var a = pool.submit(tick);
            var b = pool.submit(tick);
            var edit =
                    pool.submit(
                            () -> {
                                start.await(10, TimeUnit.SECONDS);
                                return mvc.perform(
                                                post("/api/v1" + revision)
                                                        .header(
                                                                "Authorization",
                                                                "Bearer " + f.owner())
                                                        .header("X-Context-Version", 2)
                                                        .header("Idempotency-Key", key)
                                                        .header("If-Match", "\"1\"")
                                                        .contentType(MediaType.APPLICATION_JSON)
                                                        .content(mapper.writeValueAsBytes(body)))
                                        .andReturn()
                                        .getResponse();
                            });
            a.get(20, TimeUnit.SECONDS);
            b.get(20, TimeUnit.SECONDS);
            var response = edit.get(20, TimeUnit.SECONDS);
            assertThat(response.getStatus()).isIn(200, 409);
            if (response.getStatus() == 409)
                assertThat(mapper.readTree(response.getContentAsByteArray()).path("code").asText())
                        .isEqualTo("PLAN_DISPATCH_PENDING");
        }
        dispatch.tick();
        c.key = key;
        var successor = c.post(revision, body).asText();
        c.key = null;
        assertThat(
                        db.queryForObject(
                                "select count(*) from inspection_plan where previous_id=?::uuid",
                                Integer.class,
                                plan))
                .isOne();
        db.update(
                "update inspection_plan set next_at=clock_timestamp()-interval '10 seconds' where"
                    + " id=?::uuid",
                successor);
        dispatch.tick();
        dispatch.tick();
        assertThat(
                        db.queryForList(
                                """
                                select p.revision from inspection_task t join inspection_plan p on p.id=t.plan_id
                                where t.farm_id=?::uuid order by t.slot_start
                                """,
                                Integer.class,
                                f.farm()))
                .containsExactly(1, 2);
        assertThat(
                        db.queryForList(
                                """
                                select extract(epoch from (w.due_at-t.slot_start))::int/60
                                from inspection_task t join work_item w on w.source_id=t.id and w.kind='INSPECTION'
                                where t.farm_id=?::uuid order by t.slot_start
                                """,
                                Integer.class,
                                f.farm()))
                .containsExactly(30, 90);
        assertThat(
                        db.queryForObject(
                                """
                                select count(*) from notification n join work_item w on w.id=n.work_id
                                where w.farm_id=?::uuid and w.kind='INSPECTION' and n.event='ASSIGNED'
                                """,
                                Integer.class,
                                f.farm()))
                .isEqualTo(2);
    }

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
