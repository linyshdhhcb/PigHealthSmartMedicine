package com.linyi.pighealth.health.service;

import com.linyi.pighealth.health.mapper.InspectionDispatchMapper;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

@Service
public class InspectionDispatch {
    private final InspectionDispatchMapper mapper;

    public InspectionDispatch(InspectionDispatchMapper mapper) {
        this.mapper = mapper;
    }

    @Scheduled(fixedDelayString = "${pighealth.inspection.interval-ms:30000}", initialDelay = 5000)
    @Transactional
    public void tick() {
        var farms =
                mapper.lockDueFarms();
        for (UUID farm : farms) dispatch(farm);
    }

    // Called under the same farm lock as plan changes and stock movements.
    public void dispatch(UUID farm) {
        var plans =
                mapper.lockDuePlans(farm);
        for (UUID id : plans) {
            mapper.issueTaskAndWorkItem(id);
            mapper.advancePlan(id);
        }
    }
}
