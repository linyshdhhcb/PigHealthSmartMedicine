package com.linyi.pighealth.health.dto;

import static com.linyi.pighealth.system.exception.ApiError.*;
import java.time.OffsetDateTime;
import java.util.*;

/** Typed API request models. */
public final class IncidentRequests {
    private IncidentRequests() {}

    public record Report(
            UUID clientEventId,
            UUID batchId,
            UUID penId,
            UUID houseId,
            OffsetDateTime occurredAt,
            boolean countUnknown,
            Integer affectedCount,
            String discrepancy,
            String priority,
            String description,
            List<UUID> attachmentIds,
            boolean attachmentPending) {}

    public record Change(
            UUID memberId,
            String reason,
            String description,
            List<UUID> attachmentIds,
            boolean attachmentPending) {}

    public record Shift(UUID memberId, OffsetDateTime startsAt, OffsetDateTime endsAt) {}
}
