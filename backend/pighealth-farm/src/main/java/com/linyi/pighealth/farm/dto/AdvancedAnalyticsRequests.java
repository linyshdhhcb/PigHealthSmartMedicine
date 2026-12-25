package com.linyi.pighealth.farm.dto;
import java.time.LocalDate;
import java.util.UUID;

public final class AdvancedAnalyticsRequests {
    private AdvancedAnalyticsRequests() {}
    public record Filter(LocalDate from, LocalDate to, UUID houseId, UUID penId) {}
}
