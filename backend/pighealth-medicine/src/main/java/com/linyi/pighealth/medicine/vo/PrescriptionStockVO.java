package com.linyi.pighealth.medicine.vo;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

public final class PrescriptionStockVO {
    private PrescriptionStockVO() {}
    public record Option(UUID id, UUID medicineRevisionId, String lotNo, String unit, BigDecimal balance,
        LocalDate expiresOn, long rowVersion, String expiryStatus, boolean usable, BigDecimal correctionAvailable) {}
    public record Options(boolean inventoryRequired, boolean legacyUntrackedAllowed, List<Option> lots) {}
    public record Used(UUID medicineRevisionId, UUID stockLotId, String lotNo, String unit,
        BigDecimal quantity, UUID stockEventId, String title, Integer revision) {}
    public record Action(UUID id, String kind, String reason, OffsetDateTime createdAt) {}
    public record Source(UUID prescriptionId, UUID executionEventId, UUID latestSourceId, String mode,
        List<Used> consumptions, List<Action> actions, List<Option> lots) {}
}
