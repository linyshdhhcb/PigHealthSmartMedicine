package com.linyi.pighealth.farm.vo;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

public record SensorView(UUID id, String code, UUID penId, String house, String pen, String metric,
        int maxAge, OffsetDateTime sampledAt, BigDecimal reading, String quality, String state) {}
