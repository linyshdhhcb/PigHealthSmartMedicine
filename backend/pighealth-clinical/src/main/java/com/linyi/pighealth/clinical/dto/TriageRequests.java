package com.linyi.pighealth.clinical.dto;

import static com.linyi.pighealth.system.exception.ApiError.*;
import java.util.*;

/** Typed API request models. */
public final class TriageRequests {
    private TriageRequests() {}

    public record Decision(
            String reason, String feedback, UUID memberId, UUID targetIncidentId, UUID caseId) {}
}
