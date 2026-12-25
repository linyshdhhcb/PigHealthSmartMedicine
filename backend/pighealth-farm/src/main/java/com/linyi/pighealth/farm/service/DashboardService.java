package com.linyi.pighealth.farm.service;

import com.linyi.pighealth.farm.dto.DashboardRequests.Filter;
import static com.linyi.pighealth.system.exception.ApiError.*;
import java.time.*;
import java.util.*;

/** Public business service contract; persistence and transactions belong to the implementation. */
public interface DashboardService {
    Object platform();

    Object load(UUID farm, Filter filter, String report, int page);
}
