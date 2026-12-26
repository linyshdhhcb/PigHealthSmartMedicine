package com.linyi.pighealth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.linyi.pighealth.system.exception.ApiError;
import com.linyi.pighealth.system.mapper.AccessMapper;
import com.linyi.pighealth.system.security.Access;
import com.linyi.pighealth.system.security.WebSessionCookie;
import java.sql.SQLException;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.LockSupport;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

// Fixtures must be committed so separate PostgreSQL transactions can see the same session.
@SpringBootTest(properties = "jdocindex.directory=target/race-test-index")
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "PIGHEALTH_DB_TEST", matches = "true")
class SessionLockIT {
    @Autowired AccessMapper mapper;
    @Autowired JdbcTemplate db;
    @Autowired PlatformTransactionManager transactions;
    private TransactionTemplate tx;
    private final UUID actor = UUID.randomUUID(), session = UUID.randomUUID();
    private final String token = Access.secret();

    @BeforeEach
    void fixture() {
        assertThat(db.queryForObject("select current_database()", String.class)).startsWith("muzhi_qa_race_");
        tx = new TransactionTemplate(transactions);
        tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        db.update("insert into account(id,login_norm) values (?,?)", actor, "lock" + actor);
        db.update("insert into device_session(id,account_id,token_digest,device_key,expires_at) "
                + "values (?,?,?,'lock-fixture',now()+interval '1 hour')", session, actor, Access.digest(token));
    }

    private Access.User authenticate(String method) {
        var request = new MockHttpServletRequest(method, "/api/v1/me");
        request.addHeader("Authorization", "Bearer " + token);
        request.addHeader("X-Context-Version", "1");
        request.setAttribute("requestId", UUID.randomUUID());
        return new Access(mapper, request, new WebSessionCookie("")).current();
    }

    private void assertConflict(String statement, UUID id) {
        assertThatThrownBy(() -> tx.executeWithoutResult(s -> db.queryForObject(statement, UUID.class, id)))
                .isInstanceOfSatisfying(DataAccessException.class, error ->
                        assertThat(error.getMostSpecificCause()).isInstanceOfSatisfying(SQLException.class, sql ->
                                assertThat(sql.getSQLState()).isEqualTo("55P03")));
    }

    @Test
    void sameSessionReadersOverlapButExcludeSessionAndAccountChanges() {
        tx.executeWithoutResult(outer -> {
            assertThat(authenticate("GET").sessionId()).isEqualTo(session);
            tx.executeWithoutResult(inner -> {
                db.execute("set local lock_timeout='2s'");
                assertThat(authenticate("HEAD").id()).isEqualTo(actor);
            });
            assertConflict("select id from device_session where id=? for no key update nowait", session);
            assertConflict("select id from account where id=? for no key update nowait", actor);
        });
    }

    @Test
    void aWriterStartsWithAnExclusiveSessionLock() {
        tx.executeWithoutResult(outer -> {
            assertThat(authenticate("PUT").sessionId()).isEqualTo(session);
            assertConflict("select id from device_session where id=? for share nowait", session);
        });
    }

    @Test
    void aTransactionStartedBeforeExpiryCannotReuseItsOldTimestamp() {
        tx.executeWithoutResult(outer -> {
            db.update("update device_session set expires_at=clock_timestamp() where id=?", session);
            assertThat(db.queryForObject("select expires_at>now() from device_session where id=?",
                    Boolean.class, session)).isTrue();
            assertThatThrownBy(() -> authenticate("GET")).isInstanceOf(ApiError.class).hasMessage("SESSION_EXPIRED");
        });
    }

    @ParameterizedTest
    @CsvSource({"switch,CONTEXT_CHANGED", "logout,SESSION_EXPIRED", "disable,SESSION_EXPIRED",
            "expire,SESSION_EXPIRED"})
    void waitingReaderRechecksIdentityAndVersionAfterCommit(String change, String expected) throws Exception {
        try (var executor = Executors.newSingleThreadExecutor()) {
            var pid = new CompletableFuture<Integer>();
            var reader = tx.execute(outer -> {
                switch (change) {
                    case "switch" -> db.update("update device_session set context_epoch=2 where id=?", session);
                    case "logout" -> db.update("update device_session set revoked_at=now() where id=?", session);
                    case "disable" -> db.update("update account set enabled=false where id=?", actor);
                    case "expire" -> db.update("update device_session set expires_at=now()-interval '1 hour' where id=?", session);
                    default -> throw new IllegalArgumentException();
                }
                var pending = executor.submit(() -> {
                    try {
                        tx.executeWithoutResult(inner -> {
                            db.execute("set local lock_timeout='15s'");
                            pid.complete(db.queryForObject("select pg_backend_pid()", Integer.class));
                            authenticate("GET");
                        });
                        return "ACCEPTED";
                    } catch (ApiError e) {
                        return e.getMessage();
                    }
                });
                int waiting = pid.orTimeout(10, TimeUnit.SECONDS).join();
                long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
                while (!pending.isDone() && System.nanoTime() < until) {
                    if (Boolean.TRUE.equals(db.queryForObject(
                            "select pg_backend_pid()=any(pg_blocking_pids(?))", Boolean.class, waiting))) {
                        // Administration locks the account first, then revokes its sessions.
                        // A reader waiting on the account must not already own the session.
                        if (change.equals("disable")) {
                            db.execute("set local lock_timeout='2s'");
                            assertThat(db.update("update device_session set revoked_at=now() where id=?", session))
                                    .isEqualTo(1);
                        }
                        return pending;
                    }
                    LockSupport.parkNanos(TimeUnit.MILLISECONDS.toNanos(10));
                }
                throw new AssertionError("Reader did not wait for the identity change");
            });
            assertThat(reader.get(20, TimeUnit.SECONDS)).isEqualTo(expected);
        }
    }
}
