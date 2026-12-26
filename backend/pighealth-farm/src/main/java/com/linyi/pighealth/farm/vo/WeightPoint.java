package com.linyi.pighealth.farm.vo;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

public record WeightPoint(UUID id, BigDecimal kg, OffsetDateTime measuredAt, String house, String pen) {}
