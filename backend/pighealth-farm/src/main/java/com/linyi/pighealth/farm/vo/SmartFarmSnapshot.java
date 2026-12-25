package com.linyi.pighealth.farm.vo;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Recorded business state only. No sensor measurements or inferred physical counts. */
public record SmartFarmSnapshot(Instant asOf, Farm farm, Totals totals, List<House> houses) {
    public record Farm(UUID id, String code, String name, String timezone, String status) {}
    public record Totals(int houseCount, int penCount, int enabledHouseCount, int enabledPenCount,
                         long stockCount, int recordedPenCount, int unrecordedPenCount,
                         int activeIncidentCount, int batchCount) {}
    public record House(UUID id, String code, String name, String status, long stockCount,
                        int activeIncidentCount, List<Pen> pens) {}
    public record Pen(UUID id, String code, String name, String status, long stockCount,
                      String stockState, List<Stock> stocks, int activeIncidentCount, List<Incident> incidents) {}
    public record Stock(UUID batchId, String batchCode, int count) {}
    public record Incident(UUID id, UUID batchId, String batchCode, String state,
                           Instant occurredAt, Instant receivedAt, String priority,
                           Integer affectedCount, boolean countUnknown) {}
}
