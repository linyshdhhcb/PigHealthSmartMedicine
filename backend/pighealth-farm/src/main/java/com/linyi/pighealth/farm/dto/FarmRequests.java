package com.linyi.pighealth.farm.dto;

import static com.linyi.pighealth.system.exception.ApiError.*;
import java.util.*;
import java.time.OffsetDateTime;

/** Typed API request models. */
public final class FarmRequests {
    private FarmRequests() {}

    public record Site(String code, String name, UUID houseId) {}

    public record Position(UUID batchId, UUID penId, long version) {}

    public record Movement(
            Position source, Position target, int count, String reason, List<UUID> animalIds,
            OffsetDateTime occurredAt, String exitCategory) {
        // Retain both generations of pre-V94 command receipts, including tagged movements.
        public Object receiptInput() {
            if (occurredAt != null || exitCategory != null) return this;
            return "Movement[source=" + source + ", target=" + target + ", count=" + count
                    + ", reason=" + reason + (animalIds == null || animalIds.isEmpty()
                        ? "" : ", animalIds=" + animalIds) + "]";
        }
    }

    public record Correction(Integer count, String reason) {}
}
