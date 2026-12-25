package com.linyi.pighealth.farm.dto;

import static com.linyi.pighealth.system.exception.ApiError.*;
import java.time.*;
import java.util.*;

/** Typed API request models. */
public final class DashboardRequests {
    private DashboardRequests() {}

    public record Filter(LocalDate from, LocalDate to, UUID houseId) {}
}
