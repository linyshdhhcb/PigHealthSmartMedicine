package com.linyi.pighealth.medicine.vo;

import java.math.BigDecimal;
import java.util.UUID;

public record SupplyReceipt(UUID receiptId, long version, BigDecimal received, BigDecimal returned,
        String supplier, String reference) {}
