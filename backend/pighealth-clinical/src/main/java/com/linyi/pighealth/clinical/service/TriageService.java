package com.linyi.pighealth.clinical.service;

import com.linyi.pighealth.clinical.dto.TriageRequests.Decision;
import static com.linyi.pighealth.system.exception.ApiError.*;
import java.util.*;

/** Public business service contract; persistence and transactions belong to the implementation. */
public interface TriageService {
    Object cases(UUID farm);

    UUID apply(UUID farm, UUID id, String action, Decision body);
}
