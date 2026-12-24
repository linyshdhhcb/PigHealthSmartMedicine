package com.linyi.pighealth.clinical;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PrescriptionClock {
    private final JdbcTemplate db;

    PrescriptionClock(JdbcTemplate db) {
        this.db = db;
    }

    @Scheduled(
            fixedDelayString = "${pighealth.prescription.interval-ms:30000}",
            initialDelay = 10000)
    @Transactional
    public void tick() {
        db.queryForObject("select pause_invalid_rx()", Integer.class);
    }
}
