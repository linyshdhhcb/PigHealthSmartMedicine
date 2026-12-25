package com.linyi.pighealth.ai.dto;

import static com.linyi.pighealth.system.exception.ApiError.*;
import java.util.*;

/** Typed API request models. */
public final class ModelRequests {
    private ModelRequests() {}

    public record Profile(
            String code,
            String title,
            String purpose,
            String endpointRef,
            String modelName,
            String modelRevision,
            String permittedScope,
            UUID farmId,
            Integer dimensions,
            int maxInputChars,
            int timeoutSeconds) {}
}
