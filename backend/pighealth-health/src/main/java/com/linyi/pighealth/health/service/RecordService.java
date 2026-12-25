package com.linyi.pighealth.health.service;

import com.linyi.pighealth.health.dto.RecordRequests.Correction;
import com.linyi.pighealth.health.dto.RecordRequests.Submission;
import static com.linyi.pighealth.system.exception.ApiError.*;
import java.util.*;

/** Public business service contract; persistence and transactions belong to the implementation. */
public interface RecordService {
    Object records(UUID farm);

    Object submit(UUID farm, UUID task, Submission body);

    UUID correct(UUID farm, UUID id, Correction body);

    Object result(UUID farm, UUID id);
}
