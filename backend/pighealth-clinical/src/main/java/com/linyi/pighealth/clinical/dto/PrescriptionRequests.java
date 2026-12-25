package com.linyi.pighealth.clinical.dto;

import static com.linyi.pighealth.system.exception.ApiError.*;
import java.time.OffsetDateTime;
import java.util.*;
import com.linyi.pighealth.medicine.dto.PrescriptionStockRequests.Consumption;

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
            UUID reviewerMemberId, String reason, OffsetDateTime occurredAt,
            boolean targetChecked, boolean restrictionsChecked, List<Lot> lots,
            List<Consumption> consumptions, String legacyUntrackedReason) {
        private static String b64(String value) {
            return Base64.getEncoder().encodeToString(value.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        }
        public Object commandInput() {
            // The pre-V75 receipt digest must stay byte-for-byte identical.
            Object old = lots == null || lots.isEmpty()
                ? new Action(reviewerMemberId,reason,occurredAt,targetChecked,restrictionsChecked)
                : "Change[reviewerMemberId="+reviewerMemberId+", reason="+reason+", occurredAt="+occurredAt
                    +", targetChecked="+targetChecked+", restrictionsChecked="+restrictionsChecked+", lots="
                    +lots.stream().map(l -> l==null||l.lotNo()==null?l:new Lot(l.medicineRevisionId(),b64(l.lotNo()))).toList()+"]";
            if ((consumptions==null||consumptions.isEmpty()) && (legacyUntrackedReason==null||legacyUntrackedReason.isBlank())) return old;
            var encoded=consumptions==null?List.of():consumptions.stream().map(c -> c==null?null:
                new Consumption(c.medicineRevisionId(),c.stockLotId(),c.quantity(),c.unit()==null?null:b64(c.unit()),c.lotVersion())).toList();
            return Arrays.asList(old,encoded,legacyUntrackedReason==null?null:b64(legacyUntrackedReason));
        }
    }
}
