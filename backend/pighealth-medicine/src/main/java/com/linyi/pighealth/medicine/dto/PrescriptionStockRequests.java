package com.linyi.pighealth.medicine.dto;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

public final class PrescriptionStockRequests {
    private PrescriptionStockRequests() {}
    public record Consumption(UUID medicineRevisionId, UUID stockLotId, BigDecimal quantity, String unit, Long lotVersion) {}
    public record Correction(UUID expectedSourceId, String reason, List<Consumption> consumptions) {}
}
