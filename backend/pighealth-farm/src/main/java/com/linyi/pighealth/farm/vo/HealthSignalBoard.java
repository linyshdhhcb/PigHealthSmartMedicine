package com.linyi.pighealth.farm.vo;

import java.time.*;
import java.util.*;

public record HealthSignalBoard(Settings settings, List<Entry> entries) {
    public record Settings(Integer penLimit, Integer crossLimit, long version) {}
    public record Entry(UUID id, LocalDate day, String house, String pen, int observed,
            int threshold, String status, long version, String resolution, OffsetDateTime createdAt,
            UUID caseId, String caseNo, boolean mine, Integer currentCount, boolean withdrawn) {}
}
