package com.linyi.pighealth.medicine.vo;

import java.math.BigDecimal;
import java.time.*;
import java.util.*;
public record InventoryOverview(Instant asOf,Window window,Summary summary,List<Group> groups,List<Alert> alerts,List<Trend> trend) {
    public record Window(int days,LocalDate from,LocalDate to,Instant start,Instant end){}
    public record Summary(long lotCount,long inStockLotCount,long emptyLotCount,long expiredLotCount,long expiringLotCount,
        long unknownExpiryLotCount,long lowGroupCount,long outOfStockGroupCount,long unconfiguredGroupCount){}
    public record Group(UUID medicineEntryId,String title,String code,String unit,BigDecimal balance,BigDecimal usableBalance,BigDecimal prescriptionBalance,
        BigDecimal minimumBalance,long thresholdVersion,String stockStatus,long lotCount,long expiredLotCount,long expiringLotCount,long unknownExpiryLotCount){}
    public record Alert(String type,UUID medicineEntryId,String title,String unit,UUID lotId,String lotNo,
        LocalDate expiresOn,BigDecimal balance,BigDecimal minimumBalance){}
    public record Trend(LocalDate day,String unit,BigDecimal received,BigDecimal issued,BigDecimal prescriptionIssued,
        BigDecimal reversed,BigDecimal adjustment,BigDecimal netChange){}
}
