package com.linyi.pighealth.clinical.dto;

import static com.linyi.pighealth.system.exception.ApiError.*;
import java.time.OffsetDateTime;
import java.util.*;

/** Typed API request models. */
public final class PrescriptionRequests {
    private PrescriptionRequests() {}

    public record Line(UUID medicineRevisionId, String requirements) {}

    public record Draft(
            UUID incidentId,
            UUID targetPenId,
            UUID confirmationId,
            long locationVersion,
            UUID workerMemberId,
            String basis,
            String restrictions,
            OffsetDateTime validUntil,
            List<Line> lines) {}

    public record Action(
            UUID reviewerMemberId,
            String reason,
            OffsetDateTime occurredAt,
            boolean targetChecked,
            boolean restrictionsChecked) {}

    public record Lot(UUID medicineRevisionId, String lotNo) {}

    public record Change(
            UUID reviewerMemberId,
            String reason,
            OffsetDateTime occurredAt,
            boolean targetChecked,
            boolean restrictionsChecked,
            List<Lot> lots) {
        public Object commandInput() {
            // Keep receipts created before lot capture replayable.
            return lots == null || lots.isEmpty()
                    ? new Action(
                            reviewerMemberId,
                            reason,
                            occurredAt,
                            targetChecked,
                            restrictionsChecked)
                    : new Change(
                            reviewerMemberId,
                            reason,
                            occurredAt,
                            targetChecked,
                            restrictionsChecked,
                            lots.stream()
                                    .map(
                                            l ->
                                                    l == null || l.lotNo() == null
                                                            ? l
                                                            : new Lot(
                                                                    l.medicineRevisionId(),
                                                                    Base64.getEncoder()
                                                                            .encodeToString(
                                                                                    l.lotNo()
                                                                                            .getBytes(
                                                                                                    java
                                                                                                            .nio
                                                                                                            .charset
                                                                                                            .StandardCharsets
                                                                                                            .UTF_8))))
                                    .toList());
        }
    }
}
