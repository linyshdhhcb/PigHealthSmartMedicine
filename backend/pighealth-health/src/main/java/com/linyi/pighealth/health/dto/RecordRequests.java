package com.linyi.pighealth.health.dto;

import com.linyi.pighealth.health.dto.IncidentRequests;

import static com.linyi.pighealth.system.exception.ApiError.*;
import java.time.OffsetDateTime;
import java.util.*;

/** Typed API request models. */
public final class RecordRequests {
    private RecordRequests() {}

    public record Submission(
            UUID clientEventId,
            OffsetDateTime observedAt,
            int observedCount,
            String outcome,
            List<String> answers,
            String notes,
            List<IncidentRequests.Report> incidents) {}

    public record Correction(String reason, String changes) {}
}
