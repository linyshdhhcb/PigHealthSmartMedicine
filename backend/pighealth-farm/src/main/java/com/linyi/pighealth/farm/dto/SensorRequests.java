package com.linyi.pighealth.farm.dto;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

public final class SensorRequests {
    private SensorRequests() {}
    public record Register(String code, UUID penId, String metric, Integer maxAge) {}
    public record Import(OffsetDateTime sampledAt, BigDecimal reading, String quality) {}
}
