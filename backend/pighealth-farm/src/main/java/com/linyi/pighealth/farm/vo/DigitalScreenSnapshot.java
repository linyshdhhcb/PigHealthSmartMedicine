package com.linyi.pighealth.farm.vo;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Display read model, with explicit time window and recorded-business semantics. */
public record DigitalScreenSnapshot(Instant asOf, SmartFarmSnapshot.Farm farm, Window window,
        Stock stock, Health health, Inspection inspection, Prevention prevention, Cases cases,
        Medicine medicine, List<TrendDay> trend) {
    public record Window(int days, LocalDate from, LocalDate to, Instant start, Instant end) {}
    public record Stock(long stockCount, int houseCount, int penCount, int enabledHouseCount,
        int enabledPenCount, int recordedPenCount, int unrecordedPenCount, int batchCount,
        List<HouseStock> houses) {}
    public record HouseStock(UUID id, String code, String name, long stockCount, int penCount,
        int recordedPenCount, int activeIncidentCount, String status, List<PenStock> pens) {}
    public record PenStock(UUID id, String code, String name, String status, long stockCount,
        String stockState, int activeIncidentCount) {}
    public record Health(int activeIncidentCount, long highPriorityCount, long unknownAffectedCount,
        long reportedInPeriod, long closedInPeriod, List<ActiveIncident> recentActive) {}
    public record ActiveIncident(UUID id, UUID houseId, String houseName, UUID penId, String penName,
        UUID batchId, String batchCode, String state, String priority, Instant occurredAt,
        Instant receivedAt, Integer affectedCount, boolean countUnknown) {}
    public record Inspection(long due, long done, long timely, long overdue,
        BigDecimal completionRate, BigDecimal timelyRate) {}
    public record Prevention(long activePlans, long activeTargets, long overdueTargets,
        long dueTargets, long targetCount, long completedCount, BigDecimal completionRate) {}
    public record Cases(long openCount, long openedInPeriod, long closedInPeriod, List<PhaseCount> phaseCounts) {}
    public record PhaseCount(String phase, long count) {}
    public record Medicine(long lotCount, long inStockLotCount, long emptyLotCount, long expiredLotCount,
        long expiringLotCount, long unknownExpiryLotCount, long medicineCount, List<UnitStock> byUnit,
        long movementsInPeriod) {}
    public record UnitStock(String unit, BigDecimal balance, long lotCount) {}
    public record TrendDay(LocalDate day, long reportedIncidents, long closedIncidents, long inspectionDue,
        long inspectionDone, long inspectionTimely, long newCases, long closedCases, long preventionExecutedCount) {}
}
