package com.linyi.pighealth.clinical.dto;

import static com.linyi.pighealth.system.exception.ApiError.*;
import java.util.*;

/** Typed API request models. */
public final class FollowUpRequests {
    private FollowUpRequests() {}

    public record Review(
            String findings,
            String remaining,
            String nextSteps,
            String decision,
            String conclusion,
            String summary,
            String reason) {}
}
