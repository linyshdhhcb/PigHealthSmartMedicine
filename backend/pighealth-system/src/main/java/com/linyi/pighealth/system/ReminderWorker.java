package com.linyi.pighealth.system;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;

@Service
public class ReminderWorker {
    private final JdbcTemplate db;
    private final ReminderGateway gateway;
    private final InboxService inbox;
    private final TransactionTemplate tx;
    private final AtomicBoolean busy = new AtomicBoolean();

    ReminderWorker(
            JdbcTemplate db,
            ReminderGateway gateway,
            InboxService inbox,
            org.springframework.transaction.PlatformTransactionManager manager) {
        this.db = db;
        this.gateway = gateway;
        this.inbox = inbox;
        this.tx = new TransactionTemplate(manager);
    }

    record Job(UUID id, UUID recipient, UUID notification, int attempt, int windowStart) {}

    private Job claim() {
        var jobs =
                db.query(
"""
with candidate as (
 select d.id,s.account_id from reminder_delivery d join reminder_subscription s on s.id=d.subscription_id
 where s.revoked_at is null and ((d.state='WAITING' and d.next_at<=clock_timestamp()) or
 (d.state='SENDING' and d.lease_until<=clock_timestamp()))
 order by d.next_at,d.id for update of d skip locked limit 1)
update reminder_delivery d set state='SENDING',attempt=attempt+1,lease_until=clock_timestamp()+interval '30 seconds'
from candidate c where d.id=c.id returning d.id,c.account_id,d.notification_id,d.attempt,d.window_start
""",
                        (r, i) ->
                                new Job(
                                        r.getObject(1, UUID.class),
                                        r.getObject(2, UUID.class),
                                        r.getObject(3, UUID.class),
                                        r.getInt(4),
                                        r.getInt(5)));
        return jobs.isEmpty() ? null : jobs.getFirst();
    }

    private boolean current(Job j) {
        return inbox.canRemind(j.recipient, j.notification)
                && Boolean.TRUE.equals(
                        db.queryForObject(
"""
select exists(select from reminder_delivery d join reminder_subscription s on s.id=d.subscription_id
where d.id=? and d.attempt=? and d.state='SENDING' and d.lease_until>clock_timestamp()
and d.created_at>clock_timestamp()-interval '24 hours' and s.revoked_at is null and s.account_id=?)
""",
                                Boolean.class,
                                j.id,
                                j.attempt,
                                j.recipient));
    }

    public boolean deliver() {
        if (!gateway.configured()) return false;
        var j = tx.execute(t -> claim());
        if (j == null) return false;
        int n = j.attempt - j.windowStart;
        String result;
        if (!Boolean.TRUE.equals(tx.execute(t -> current(j)))) result = "STALE";
        else if (n > 3) result = "LEASE_LIMIT";
        else result = gateway.send(j.id, j.recipient);
        String state =
                result == null
                        ? "SENT"
                        : "STALE".equals(result)
                                ? "CANCELLED"
                                : n >= 3 || "REJECTED".equals(result) ? "FAILED" : "WAITING";
        db.update(
"""
update reminder_delivery set state=?,lease_until=null,last_error=?,next_at=clock_timestamp()+?*interval '1 second',
failed_at=case when ?='FAILED' then clock_timestamp() end,
sent_at=case when ?='SENT' then clock_timestamp() end
where id=? and state='SENDING' and attempt=? and lease_until>clock_timestamp()
""",
                state,
                result,
                n == 1 ? 30 : 120,
                state,
                state,
                j.id,
                j.attempt);
        return true;
    }

    @Scheduled(fixedDelayString = "${pighealth.reminder.interval-ms:5000}", initialDelay = 5000)
    public void tick() {
        if (!gateway.configured() || !busy.compareAndSet(false, true)) return;
        Thread.ofVirtual()
                .name("reminder-delivery")
                .start(
                        () -> {
                            try {
                                for (int i = 0; i < 20 && deliver(); i++) {}
                            } finally {
                                busy.set(false);
                            }
                        });
    }
}
