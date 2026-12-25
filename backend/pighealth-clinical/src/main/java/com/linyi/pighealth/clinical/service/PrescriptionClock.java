package com.linyi.pighealth.clinical.service;

import com.linyi.pighealth.clinical.mapper.PrescriptionClockMapper;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PrescriptionClock {
    private final PrescriptionClockMapper mapper;

    public PrescriptionClock(PrescriptionClockMapper mapper) {
        this.mapper = mapper;
    }

    @Scheduled(
            fixedDelayString = "${pighealth.prescription.interval-ms:30000}",
            initialDelay = 10000)
    @Transactional
    public void tick() {
        mapper.pauseInvalidPrescriptions();
    }
}
