package com.linyi.pighealth.system.dto;


/** Typed API request models. */
public final class HandoverRequests {
    private HandoverRequests() {}

    public record Proposal(String targetIdentity, String reason) {}
}
