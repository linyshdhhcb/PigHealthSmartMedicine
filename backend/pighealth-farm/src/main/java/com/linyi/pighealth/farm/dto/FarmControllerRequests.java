package com.linyi.pighealth.farm.dto;

import com.linyi.pighealth.farm.service.FarmService.*;

/** Typed API request models. */
public final class FarmControllerRequests {
    private FarmControllerRequests() {}

    public record Reason(String reason) {}
}
