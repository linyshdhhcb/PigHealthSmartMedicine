package com.linyi.pighealth.medicine.dto;

import static com.linyi.pighealth.system.exception.ApiError.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;

/** Typed API request models. */
public final class InventoryRequests {
    private InventoryRequests() {}

    public record NewLot(UUID medicineRevisionId, String lotNo, String unit,
            LocalDate expiresOn, BigDecimal quantity, String reason) {}

    public record Threshold(UUID medicineEntryId,String unit,BigDecimal minimumBalance) {}

    public record Expiry(LocalDate expiresOn,String reason) {}
    public record Supply(String action, UUID receiptId, String supplier, String reference,
            BigDecimal quantity, String reason) {}

    public record Movement(String kind, BigDecimal quantity, UUID reversedEventId, String reason) {}
}
