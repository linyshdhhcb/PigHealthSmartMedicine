package com.linyi.pighealth.farm.dto;

import static com.linyi.pighealth.system.exception.ApiError.*;
import java.util.*;

/** Typed API request models. */
public final class FarmRequests {
    private FarmRequests() {}

    public record Site(String code, String name, UUID houseId) {}

    public record Position(UUID batchId, UUID penId, long version) {}

    public record Movement(
            Position source, Position target, int count, String reason, List<UUID> animalIds) {
        // Preserve the digest of untagged commands submitted before individual files were
        // introduced.
        public Object receiptInput() {
            return animalIds == null || animalIds.isEmpty()
                    ? "Movement[source="
                            + source
                            + ", target="
                            + target
                            + ", count="
                            + count
                            + ", reason="
                            + reason
                            + "]"
                    : this;
        }
    }

    public record Correction(Integer count, String reason) {}
}
