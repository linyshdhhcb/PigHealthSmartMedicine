package com.linyi.pighealth;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.linyi.pighealth.system.security.Access;
import java.time.OffsetDateTime;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.LockSupport;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@SpringBootTest(properties = "jdocindex.directory=target/race-test-index")
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "PIGHEALTH_DB_TEST", matches = "true")
class HandoverContentionIT {
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate db;
    @Autowired ObjectMapper json;
    @Autowired PlatformTransactionManager transactions;
    private final FarmAccessTest client = new FarmAccessTest();
    private FarmAccessTest.Field f;
    private UUID farm;

    @BeforeEach
    void setup() throws Exception {
        assertThat(db.queryForObject("select current_database()", String.class)).startsWith("muzhi_qa_race_");
        client.mvc = mvc;
        client.db = db;
        client.json = json;
        f = client.fieldSetup();
        farm = UUID.fromString(f.farm());
    }

    private UUID propose() throws Exception {
        client.token = f.owner();
        var body = Map.of("targetIdentity", "staff" + client.suffix, "reason", "rotation");
        String path = f.path() + "/handovers";
        client.key = UUID.randomUUID().toString();
        var proposal = client.post(path, body);
        assertThat(client.post(path, body)).isEqualTo(proposal);
        client.key = null;
        return UUID.fromString(proposal.asText());
    }

    private JsonNode postAsHandoverExpires(UUID id, String path, Object body, int expected) throws Exception {
        try (var executor = Executors.newSingleThreadExecutor()) {
            var response = new TransactionTemplate(transactions).execute(tx -> {
                db.queryForObject("select id from farm where id=? for update", UUID.class, farm);
                var pending = executor.submit(() -> client.send("POST", path, body, expected));
                long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(12);
                while (!pending.isDone() && System.nanoTime() < deadline) {
                    boolean blocked = Boolean.TRUE.equals(db.queryForObject("""
                            select exists(select from pg_locks
                              where not granted and pid<>pg_backend_pid()
                                and pg_backend_pid()=any(pg_blocking_pids(pid)))
                            """, Boolean.class));
                    if (blocked) {
                        // Move the synthetic deadline between the blocked transaction's start
                        // and the moment it obtains the farm lock, without timing sleeps.
                        assertThat(db.update("update manager_handover set expires_at=clock_timestamp() where id=?", id))
                                .isOne();
                        return pending;
                    }
                    LockSupport.parkNanos(TimeUnit.MILLISECONDS.toNanos(10));
                }
                throw new AssertionError("Handover request did not block on the farm lock");
            });
            return response.get(20, TimeUnit.SECONDS);
        }
    }

    @Test
    void concurrentProposalReplacesOnlyAnExpiredHandover() throws Exception {
        UUID old = propose();
        String path = f.path() + "/handovers";
        var body = Map.of("targetIdentity", "staff" + client.suffix, "reason", "new rotation");
        assertThat(client.send("POST", path, body, 409).path("code").asText()).isEqualTo("DATA_CONFLICT");
        client.key = UUID.randomUUID().toString();
        var next = postAsHandoverExpires(old, path, body, 200);
        assertThat(client.post(path, body)).isEqualTo(next);
        assertThat(db.queryForList("""
                select id from manager_handover where farm_id=? and status in ('PENDING','ACCEPTED')
                """, UUID.class, farm)).containsExactly(UUID.fromString(next.asText()));
        assertThat(db.queryForObject("""
                select count(*) from manager_handover h join work_item w on w.source_id=h.id
                join notification n on n.work_id=w.id and n.recipient=h.incoming
                where h.id=? and h.status='CANCELLED' and w.kind='HANDOVER' and w.status='CANCELLED'
                  and n.event='CANCELLED'
                """, Integer.class, old)).isOne();
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void deadlineReachedWhileWaitingForFarmLockDeniesTransition(boolean confirm) throws Exception {
        UUID id = propose();
        client.token = f.worker();
        String accept = "/me/handovers/" + id + "/accept";
        if (confirm) {
            client.post(accept, Map.of());
            client.sign("admin");
            client.version = 2;
        }
        String path = confirm ? "/platform/handovers/" + id + "/confirm" : accept;
        client.key = UUID.randomUUID().toString();
        var response = postAsHandoverExpires(id, path, Map.of(), 412);
        assertThat(response.path("code").asText()).isEqualTo("VERSION_MISMATCH");
        assertThat(db.queryForObject("select status from manager_handover where id=?", String.class, id))
                .isEqualTo(confirm ? "ACCEPTED" : "PENDING");
        assertThat(db.queryForObject("select count(*) from command_receipt where key=?", Integer.class,
                UUID.fromString(client.key))).isZero();
        assertThat(db.queryForObject("""
                select count(*) from audit_event where action=? and subject=? and outcome='SUCCESS'
                """, Integer.class, "POST /api/v1" + path, id)).isZero();
        assertThat(db.queryForObject("""
                select count(*) from farm_supervisor s join manager_handover h on h.farm_id=s.farm_id
                where h.id=? and s.account_id=h.outgoing
                """, Integer.class, id)).isOne();
    }

    @Test
    void confirmationRollsBackIfTheIncomingAccountLockOutlastsTheDeadline() throws Exception {
        UUID id = propose();
        client.token = f.worker();
        client.post("/me/handovers/" + id + "/accept", Map.of());
        client.sign("admin");
        client.version = 2;
        client.key = UUID.randomUUID().toString();
        String path = "/platform/handovers/" + id + "/confirm";
        // The approval already owns the farm and the proposal locks when it waits
        // for the incoming account. The final write must still check the deadline.
        try (var executor = Executors.newSingleThreadExecutor()) {
            db.update("update manager_handover set expires_at=clock_timestamp()+interval '3 seconds' where id=?", id);
            var response = new TransactionTemplate(transactions).execute(tx -> {
                db.queryForObject("""
                        select a.id from account a join manager_handover h on h.incoming=a.id
                        where h.id=? for update of a
                        """, UUID.class, id);
                var pending = executor.submit(() -> client.send("POST", path, Map.of(), 412));
                long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
                while (!pending.isDone() && System.nanoTime() < deadline) {
                    if (Boolean.TRUE.equals(db.queryForObject("""
                            select expires_at <= clock_timestamp() and exists(
                              select from pg_locks where not granted and pid<>pg_backend_pid()
                              and pg_backend_pid()=any(pg_blocking_pids(pid)))
                            from manager_handover where id=?
                            """, Boolean.class, id))) return pending;
                    LockSupport.parkNanos(TimeUnit.MILLISECONDS.toNanos(40));
                }
                throw new AssertionError("Approval did not wait on the account past expiry");
            });
            assertThat(response.get(20, TimeUnit.SECONDS).path("code").asText()).isEqualTo("VERSION_MISMATCH");
        }
        assertThat(db.queryForObject("""
                select count(*) from manager_handover h join farm_supervisor s on s.farm_id=h.farm_id
                where h.id=? and h.status='ACCEPTED' and h.row_version=2 and s.account_id=h.outgoing
                """, Integer.class, id)).isOne();
        assertThat(db.queryForObject("select count(*) from command_receipt where key=?", Integer.class,
                UUID.fromString(client.key))).isZero();
        assertThat(db.queryForObject("""
                select count(*) from audit_event where subject=? and action='HANDOVER_CONFIRMED'
                """, Integer.class, id)).isZero();
        assertThat(db.queryForObject("""
                select count(*) from work_item w join notification n on n.work_id=w.id
                where w.source_id=? and w.kind='REVIEW' and n.event='DONE'
                """, Integer.class, id)).isZero();
    }

    @Test
    void managerReplayPreservesOneApprovalAndCannotRestoreTheFormerManagersAccess() throws Exception {
        String proposalKey = UUID.randomUUID().toString();
        client.key = proposalKey;
        String path = f.path() + "/handovers";
        var body = Map.of("targetIdentity", "staff" + client.suffix, "reason", "rotation");
        var id = client.post(path, body);
        String accept = "/me/handovers/" + id.asText() + "/accept";
        client.token = f.worker();
        client.key = UUID.randomUUID().toString();
        assertThat(client.post(accept, Map.of())).isEqualTo(id);
        assertThat(client.post(accept, Map.of())).isEqualTo(id);
        client.key = null;
        client.sign("admin");
        String confirm = "/platform/handovers/" + id.asText() + "/confirm";
        client.key = UUID.randomUUID().toString();
        client.version = 2;
        assertThat(client.post(confirm, Map.of())).isEqualTo(id);
        assertThat(client.post(confirm, Map.of())).isEqualTo(id);
        client.key = null;
        client.send("POST", confirm, Map.of(), 412);
        client.token = f.owner();
        client.epoch = 2;
        client.key = proposalKey;
        client.send("POST", path, body, 404);
        assertThat(db.queryForObject("""
                select count(*) from farm_supervisor s join manager_handover h on h.farm_id=s.farm_id
                where h.id=?::uuid and s.account_id=h.incoming and h.status='CONFIRMED' and h.row_version=3
                """, Integer.class, id.asText())).isOne();
        assertThat(db.queryForObject("""
                select count(*) from work_item w join notification n on n.work_id=w.id
                where w.source_id=?::uuid and w.kind='HANDOVER' and w.status='DONE' and n.event='DONE'
                  and n.recipient=w.assignee
                """, Integer.class, id.asText())).isOne();
        assertThat(db.queryForObject("""
                select count(*) from audit_event where subject=?::uuid and action='HANDOVER_CONFIRMED'
                """, Integer.class, id.asText())).isOne();
    }

    @Test
    void committedApprovalCanReplayAlongsideSessionReadersButStillRechecksAuthority() throws Exception {
        UUID id = propose();
        client.token = f.worker();
        client.post("/me/handovers/" + id + "/accept", Map.of());
        String admin = client.sign("admin");
        client.version = 2;
        UUID key = UUID.randomUUID();
        client.key = key.toString();
        String path = "/platform/handovers/" + id + "/confirm";
        var approved = client.post(path, Map.of());
        assertThat(approved.asText()).isEqualTo(id.toString());

        // Hold both potential bottlenecks on another connection. A committed receipt
        // only needs a shared session lock and must not queue behind a key writer.
        try (var executor = Executors.newSingleThreadExecutor()) {
            new TransactionTemplate(transactions).executeWithoutResult(tx -> {
                db.queryForObject("select id from device_session where token_digest=? for share",
                        UUID.class, Access.digest(admin));
                db.queryForObject("select pg_advisory_xact_lock(?)", Object.class, key.getLeastSignificantBits());
                var replay = executor.submit(() -> client.post(path, Map.of()));
                try {
                    assertThat(replay.get(10, TimeUnit.SECONDS)).isEqualTo(approved);
                } catch (Exception e) {
                    throw new AssertionError("Committed confirmation did not replay while locks were held", e);
                }
            });
        }
        assertThat(client.send("POST", "/platform/handovers/" + id + "/cancel", Map.of(), 409)
                .path("code").asText()).isEqualTo("KEY_REUSED");
        client.epoch = 2;
        assertThat(client.send("POST", path, Map.of(), 409).path("code").asText()).isEqualTo("CONTEXT_CHANGED");
        client.token = f.worker();
        client.send("POST", path, Map.of(), 403);
        client.token = admin;
        client.epoch = 1;
        assertThat(db.update("update device_session set revoked_at=clock_timestamp() where token_digest=?",
                Access.digest(admin))).isOne();
        client.send("POST", path, Map.of(), 401);
        assertThat(db.queryForObject("select count(*) from command_receipt where key=? and subject=?",
                Integer.class, key, id)).isOne();
        assertThat(db.queryForObject("select count(*) from audit_event where subject=? and action='HANDOVER_CONFIRMED'",
                Integer.class, id)).isOne();
        assertThat(db.queryForObject("""
                select count(*) from work_item w join notification n on n.work_id=w.id
                join device_session s on s.account_id=n.recipient
                where w.source_id=? and w.kind='REVIEW' and n.event='DONE' and s.token_digest=?
                """, Integer.class, id, Access.digest(admin))).isOne();
    }

    @Test
    void transferReplayRechecksFarmAccessAndCannotDeliverTwice() throws Exception {
        db.update("""
                insert into role_grant(farm_id,membership_id,role,pen_id,granted_by)
                select farm_id,id,'WORKER',?::uuid,account_id from membership where id=?::uuid
                """, f.pen(), f.vetId());
        String jobs = f.path() + "/work-items";
        UUID work = UUID.fromString(client.post(jobs, Map.of("penId", f.pen(), "memberId", f.workerId(),
                "role", "WORKER", "priority", "NORMAL", "title", "rotation",
                "dueAt", OffsetDateTime.now().plusHours(2).toString())).asText());
        String offer = jobs + "/" + work + "/offer";
        var body = Map.of("memberId", f.vetId(), "reason", "rotation");
        client.key = UUID.randomUUID().toString();
        var proposal = client.post(offer, body);
        assertThat(client.post(offer, body)).isEqualTo(proposal);
        assertThat(client.send("POST", offer, Map.of("memberId", f.vetId(), "reason", "other"), 409)
                .path("code").asText()).isEqualTo("KEY_REUSED");
        client.key = null;
        String accept = f.path() + "/work-transfers/" + proposal.asText() + "/accept";
        client.token = f.worker();
        // A non-recipient cannot claim this transfer, even after the holder of
        // a shared farm lock commits. Reject without queuing for an exclusive lock.
        try (var executor = Executors.newSingleThreadExecutor()) {
            new TransactionTemplate(transactions).executeWithoutResult(tx -> {
                db.queryForObject("select id from farm where id=? for share", UUID.class, farm);
                var attempt = executor.submit(() -> client.send("POST", accept, Map.of(), 409));
                try {
                    assertThat(attempt.get(10, TimeUnit.SECONDS).path("code").asText())
                            .isEqualTo("TRANSFER_UNAVAILABLE");
                } catch (Exception e) {
                    throw new AssertionError("Wrong recipient queued behind a reader", e);
                }
            });
        }
        client.token = f.vet();
        client.key = UUID.randomUUID().toString();
        assertThat(client.post(accept, Map.of())).isEqualTo(proposal);
        assertThat(client.post(accept, Map.of())).isEqualTo(proposal);
        assertThat(db.queryForObject("""
                select count(*) from notification n join work_item w on w.id=n.work_id
                where w.id=? and w.status='OPEN' and w.row_version=2 and w.round_no=2
                  and n.recipient=w.assignee and n.round_no=2 and n.event='REASSIGNED'
                """, Integer.class, work)).isOne();
        assertThat(db.queryForObject("""
                select count(*) from audit_event where subject=? and outcome='SUCCESS' and action=?
                """, Integer.class, UUID.fromString(proposal.asText()), "POST /api/v1" + accept)).isOne();
        db.update("update membership set status='SUSPENDED' where id=?::uuid", f.vetId());
        client.send("POST", accept, Map.of(), 404);
        assertThat(db.queryForObject("select count(*) from command_receipt where key=?", Integer.class,
                UUID.fromString(client.key))).isOne();
    }
}
