package com.linyi.pighealth.farm.vo;
import java.time.*;
import java.math.BigDecimal;
import java.util.*;

public record AdvancedAnalyticsSnapshot(LocalDate from, LocalDate to, String timezone, OffsetDateTime asOf,
    UUID houseId, UUID penId, List<Pen> pens, List<Day> daily, List<Disease> diseases,
    List<Efficiency> efficiency) {
    public record Pen(UUID id, UUID houseId, String house, String name, String code) {}
    public record Day(LocalDate day, long incidentReported, long incidentAccepted, long incidentClosed,
       long inspectionDue, long inspectionDone, long inspectionTimely, long roundOpened, long roundClosed,
       long preventionDue, long preventionCompleted) {}
    public record Disease(String category, String disease, String classification, long count) {}
    public record Efficiency(String metric, long population, long completed, long durationSamples,
        BigDecimal medianSeconds, BigDecimal p90Seconds) {}
}
