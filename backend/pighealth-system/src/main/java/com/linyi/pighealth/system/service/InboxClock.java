package com.linyi.pighealth.system.service;

import com.linyi.pighealth.system.mapper.InboxClockMapper;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@EnableScheduling
public class InboxClock {
    private final InboxClockMapper mapper;

    public InboxClock(InboxClockMapper mapper) {
        this.mapper = mapper;
    }

    // Leave overdue duties open. A failed transaction leaves the round eligible on the next tick.
    @Scheduled(fixedDelayString = "${pighealth.inbox.interval-ms:60000}", initialDelay = 10000)
    @Transactional
    public void tick() {
        mapper.requeueUnassigned();
        mapper.expireAndNotify();
        mapper.notifyOverdue();
    }
}
