package com.linyi.pighealth.clinical.dto;

import static com.linyi.pighealth.system.exception.ApiError.*;
import java.time.OffsetDateTime;
import java.util.*;

/** Typed API request models. */
public final class PreventionRequests {
    private PreventionRequests() {}

    public record Target(UUID penId, long locationVersion, int count, UUID prescriptionId) {}

    public record Plan(
            String code,
            String title,
            UUID batchId,
            String reviewRequired,
            OffsetDateTime windowStart,
            OffsetDateTime windowEnd,
            boolean medicated,
            List<Target> targets) {}

    public record Action(
            UUID memberId,
            Integer completed,
            String reason,
            OffsetDateTime occurredAt,
            UUID penId,
            long locationVersion,
            UUID prescriptionId,
            OffsetDateTime windowStart,
            OffsetDateTime windowEnd) {}

    public record Handover(UUID memberId, String reason, Map<UUID, Long> versions) {}
}
