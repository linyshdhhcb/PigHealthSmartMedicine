package com.linyi.pighealth.system.worker;

import com.linyi.pighealth.system.integration.ReminderGateway;
import com.linyi.pighealth.system.service.InboxService;

import com.linyi.pighealth.system.mapper.ReminderWorkerMapper;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;

@Service
public class ReminderWorker {
    private final ReminderWorkerMapper mapper;
    private final ReminderGateway gateway;
    private final InboxService inbox;
    private final TransactionTemplate tx;
    private final AtomicBoolean busy = new AtomicBoolean();

    public ReminderWorker(
            ReminderWorkerMapper mapper,
            ReminderGateway gateway,
            InboxService inbox,
            org.springframework.transaction.PlatformTransactionManager manager) {
        this.mapper = mapper;
        this.gateway = gateway;
        this.inbox = inbox;
        this.tx = new TransactionTemplate(manager);
    }

    public record Job(UUID id, UUID recipient, UUID notification, int attempt, int windowStart) {}

    private Job claim() {
        var jobs =
                mapper.claim();
        if (jobs.isEmpty()) return null;
        var row = jobs.getFirst();
        return new Job((UUID) row.get("id"), (UUID) row.get("account_id"),
                (UUID) row.get("notification_id"), ((Number) row.get("attempt")).intValue(),
                ((Number) row.get("window_start")).intValue());
    }

    private boolean current(Job j) {
        return inbox.canRemind(j.recipient, j.notification)
                && Boolean.TRUE.equals(
                        mapper.isCurrent(j.id, j.attempt, j.recipient));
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
        mapper.finishAttempt(state, result, n == 1 ? 30 : 120, j.id, j.attempt);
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
