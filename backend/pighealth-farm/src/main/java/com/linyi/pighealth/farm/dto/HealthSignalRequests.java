package com.linyi.pighealth.farm.dto;

public final class HealthSignalRequests {
    private HealthSignalRequests() {}
    public record Rule(Integer penLimit, Integer crossLimit, long expectedVersion) {}
    public record Transfer(String caseNo, String reason) {}
    public record Decision(String result, String reason) {}
}
