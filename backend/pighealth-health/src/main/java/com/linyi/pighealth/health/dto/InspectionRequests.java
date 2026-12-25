package com.linyi.pighealth.health.dto;

import static com.linyi.pighealth.system.exception.ApiError.*;
import java.time.OffsetDateTime;
import java.util.*;

/** Typed API request models. */
public final class InspectionRequests {
    private InspectionRequests() {}

    public record Plan(
            String name,
            UUID batchId,
            UUID penId,
            UUID memberId,
            OffsetDateTime firstAt,
            int cadenceDays,
            int deadlineMinutes,
            List<String> checklist) {}

    public record Action(UUID memberId, String reason) {}

    public record Revision(Plan plan, String reason) {}
}
