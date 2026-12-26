package com.linyi.pighealth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

// Suspend a writer before commit. The next request must run on a different
// connection while all locks of the first transaction remain held.
@SpringBootTest(properties = "jdocindex.directory=target/race-test-index")
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "PIGHEALTH_DB_TEST", matches = "true")
class InboxWriteConcurrencyIT {
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate db;
    @Autowired ObjectMapper json;
    @Autowired PlatformTransactionManager transactions;
    private final FarmAccessTest client = new FarmAccessTest();
    private FarmAccessTest.Field field;
    private TransactionTemplate tx;
    private UUID farm, workerJob, vetJob;

    @BeforeEach
    void setup() throws Exception {
        assertThat(db.queryForObject("select current_database()", String.class)).startsWith("muzhi_qa_race_");
        tx = new TransactionTemplate(transactions);
        tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        client.mvc = mvc;
        client.db = db;
        client.json = json;
        field = client.fieldSetup();
        farm = UUID.fromString(field.farm());
        workerJob = create(field.workerId(), "WORKER");
        vetJob = create(field.vetId(), "VET");
    }

    private UUID create(String member, String role) throws Exception {
        return UUID.fromString(client.post(field.path() + "/work-items", Map.of(
                "title", "round " + role, "memberId", member, "penId", field.pen(),
                "role", role, "priority", "NORMAL", "dueAt", OffsetDateTime.now().plusHours(2))).asText());
    }

    private UUID notice(UUID job) {
        return db.queryForObject("select id from notification where work_id=? and event='ASSIGNED'",
                UUID.class, job);
    }

    private void submit(String token, String method, String path, UUID key, int expected) {
        client.token = token;
        client.key = key == null ? null : key.toString();
        try {
            client.send(method, path, method.equals("PUT") ? null : Map.of("reason", "verified"), expected);
        } catch (Exception e) {
            throw new AssertionError(e);
        }
    }

    private void markRead(String token, UUID notice, int expected) {
        submit(token, "PUT", field.path() + "/notifications/" + notice + "/read", null, expected);
    }

    private void complete(String token, UUID work, UUID key, int expected) {
        submit(token, "POST", field.path() + "/work-items/" + work + "/complete", key, expected);
    }

    private void assertLocked(String sql, UUID id) {
        assertThatThrownBy(() -> tx.executeWithoutResult(s -> db.queryForObject(sql, UUID.class, id)))
                .isInstanceOfSatisfying(DataAccessException.class, error ->
                        assertThat(error.getMostSpecificCause()).isInstanceOfSatisfying(SQLException.class, cause ->
                                assertThat(cause.getSQLState()).isEqualTo("55P03")));
    }

    @Test
    void twoRecipientsCanReadTogetherAndPendingReminderIsCancelled() {
        UUID workerNote = notice(workerJob), vetNote = notice(vetJob);
        db.update("""
                with subscription as (
                  insert into reminder_subscription(account_id)
                  select recipient from notification where id=? returning id
                )
                insert into reminder_delivery(subscription_id,notification_id,next_at)
                select id,?,now()+interval '1 day' from subscription
                """, workerNote, workerNote);
        tx.executeWithoutResult(outer -> {
            markRead(field.worker(), workerNote, 200);
            assertLocked("select id from notification where id=? for no key update nowait", workerNote);
            assertLocked("select id from farm where id=? for no key update nowait", farm);
            tx.executeWithoutResult(inner -> {
                db.execute("set local lock_timeout='2s'");
                markRead(field.vet(), vetNote, 200);
            });
        });
        assertThat(db.queryForObject("select count(*) from notification where id in (?,?) and read_at is not null",
                Integer.class, workerNote, vetNote)).isEqualTo(2);
        assertThat(db.queryForObject("select state from reminder_delivery where notification_id=? and last_error='READ'",
                String.class, workerNote)).isEqualTo("CANCELLED");
        String timestamp = "select read_at from notification where id=?";
        var firstRead = db.queryForObject(timestamp, OffsetDateTime.class, workerNote);
        markRead(field.worker(), workerNote, 200);
        assertThat(db.queryForObject(timestamp, OffsetDateTime.class, workerNote)).isEqualTo(firstRead);
    }

    @Test
    void independentCompletionsOverlapButKeepVersionReceiptHistoryAndDelivery() {
        UUID workerKey = UUID.randomUUID(), vetKey = UUID.randomUUID();
        tx.executeWithoutResult(outer -> {
            complete(field.worker(), workerJob, workerKey, 200);
            assertLocked("select id from work_item where id=? for update nowait", workerJob);
            assertLocked("select id from farm where id=? for no key update nowait", farm);
            tx.executeWithoutResult(inner -> {
                db.execute("set local lock_timeout='2s'");
                complete(field.vet(), vetJob, vetKey, 200);
            });
        });
        complete(field.worker(), workerJob, workerKey, 200);
        complete(field.worker(), workerJob, UUID.randomUUID(), 412);
        assertThat(db.queryForObject("select count(*) from command_receipt where key in (?,?) and farm_id=?",
                Integer.class, workerKey, vetKey, farm)).isEqualTo(2);
        for (var job : new UUID[]{workerJob, vetJob}) {
            assertThat(db.queryForObject("select row_version from work_item where id=? and status='DONE'",
                    Long.class, job)).isEqualTo(2L);
            assertThat(db.queryForObject("""
                    select count(*) from audit_event e join audit_change c on c.request_id=e.request_id
                    where e.subject=? and e.farm_id=? and e.outcome='SUCCESS' and c.entity='work_item'
                      and c.before_state->>'status'='OPEN' and c.after_state->>'status'='DONE'
                    """, Integer.class, job, farm)).isOne();
            // The assignee and farm supervisor each receive one completion message.
            assertThat(db.queryForObject("select count(*) from notification where work_id=? and event='DONE'",
                    Integer.class, job)).isEqualTo(2);
        }
    }

    @Test
    void wrongRecipientAndScopeCannotWriteAndManagerCancellationRemainsExclusive() {
        var note = notice(workerJob);
        for (var actor : new String[]{field.owner(), field.vet()}) {
            markRead(actor, note, 404);
        }
        complete(field.owner(), workerJob, UUID.randomUUID(), 403);
        complete(field.vet(), workerJob, UUID.randomUUID(), 404);
        submit(field.worker(), "PUT", "/farms/" + UUID.randomUUID() + "/notifications/" + note + "/read",
                null, 404);
        tx.executeWithoutResult(outer -> {
            submit(field.owner(), "POST", field.path() + "/work-items/" + vetJob + "/cancel",
                    UUID.randomUUID(), 200);
            assertLocked("select id from farm where id=? for share nowait", farm);
        });
        db.update("update farm set status='FROZEN' where id=?", farm);
        markRead(field.worker(), note, 404);
        complete(field.worker(), workerJob, UUID.randomUUID(), 404);
        assertThat(db.queryForObject("select read_at is null from notification where id=?", Boolean.class, note))
                .isTrue();
        assertThat(db.queryForObject("select status from work_item where id=?", String.class, workerJob))
                .isEqualTo("OPEN");
    }
}
