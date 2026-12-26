package com.linyi.pighealth.farm.dto;

import static com.linyi.pighealth.system.exception.ApiError.*;
import java.util.*;

/** Typed API request models. */
public final class AnimalRequests {
    private AnimalRequests() {}

    public record Registration(String earTag, UUID batchId, UUID penId, long locationVersion) {}

    public record Link(UUID caseId, UUID incidentId) {}

    public record Weight(UUID assignmentId, java.math.BigDecimal kg) {}
}
