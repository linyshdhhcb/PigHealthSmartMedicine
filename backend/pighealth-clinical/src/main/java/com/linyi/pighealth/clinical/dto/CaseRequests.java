package com.linyi.pighealth.clinical.dto;

import static com.linyi.pighealth.system.exception.ApiError.*;
import java.time.OffsetDateTime;
import java.util.*;

/** Typed API request models. */
public final class CaseRequests {
    private CaseRequests() {}

    public record Step(UUID memberId, String body, String feedbackRequired, OffsetDateTime dueAt) {}

    public record Input(
            UUID memberId,
            UUID consultationId,
            String kind,
            String body,
            OffsetDateTime expiresAt,
            UUID incidentId,
            UUID targetPenId,
            Long locationVersion,
            String feedbackRequired,
            OffsetDateTime dueAt,
            OffsetDateTime followUpDueAt,
            String reason,
            Long caseVersion,
            List<Step> additionalTasks) {}

    public record Adoption(
            UUID messageId, List<String> selectedEvidence, String editedText, boolean confirmed) {}
}
