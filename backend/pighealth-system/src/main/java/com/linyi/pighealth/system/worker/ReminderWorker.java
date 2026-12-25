package com.linyi.pighealth.system.worker;

import com.linyi.pighealth.system.integration.ReminderGateway;
import com.linyi.pighealth.system.integration.ReminderEmailGateway;
import com.linyi.pighealth.system.vo.ReminderViews.Job;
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
    private final ReminderEmailGateway email;
    private final InboxService inbox;
    private final TransactionTemplate tx;
    private final AtomicBoolean busy = new AtomicBoolean();

    public ReminderWorker(
            ReminderWorkerMapper mapper,
            ReminderGateway gateway,
            ReminderEmailGateway email,
            InboxService inbox,
            org.springframework.transaction.PlatformTransactionManager manager) {
        this.mapper = mapper;
        this.gateway = gateway;
        this.email = email;
        this.inbox = inbox;
        this.tx = new TransactionTemplate(manager);
    }

    private Job claim() {
        var jobs = mapper.claim(gateway.configured(),email.configured());
        return jobs.isEmpty() ? null : jobs.getFirst();
    }

    private boolean current(Job j) {
        return inbox.canRemind(j.recipient(), j.notification())
                && Boolean.TRUE.equals(
                        mapper.isCurrent(j.id(), j.attempt(), j.recipient()));
    }

    public boolean deliver() {
        if (!gateway.configured() && !email.configured()) return false;
        var j = tx.execute(t -> claim());
        if (j == null) return false;
        int n = j.attempt() - j.windowStart();
        String result;
        if (!Boolean.TRUE.equals(tx.execute(t -> current(j)))) result = "STALE";
        else if ("EMAIL".equals(j.channel()) && j.recovered()) result = "UNKNOWN";
        else if (n > 3) result = "LEASE_LIMIT";
        else if ("EMAIL".equals(j.channel())) {
            // An expired SMTP lease can mean a successful remote acceptance with lost local acknowledgment.
            String recipient = tx.execute(t -> mapper.verifiedRecipient(j.id(), j.recipient()));
            result = email.send(j.id(),recipient);
        } else result = gateway.send(j.id(), j.recipient());
        String state =
                result == null
                        ? "SENT"
                        : "STALE".equals(result)
                                ? "CANCELLED"
                                : n >= 3 || "REJECTED".equals(result) || "UNKNOWN".equals(result) ? "FAILED" : "WAITING";
        mapper.finishAttempt(state, result, n == 1 ? 30 : 120, j.id(), j.attempt());
        return true;
    }

    @Scheduled(fixedDelayString = "${pighealth.reminder.interval-ms:5000}", initialDelayString = "${pighealth.reminder.initial-delay-ms:5000}")
    public void tick() {
        if ((!gateway.configured() && !email.configured()) || !busy.compareAndSet(false, true)) return;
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
