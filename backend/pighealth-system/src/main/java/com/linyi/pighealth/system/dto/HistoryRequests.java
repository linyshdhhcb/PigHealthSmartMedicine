package com.linyi.pighealth.system.dto;

import static com.linyi.pighealth.system.exception.ApiError.*;
import java.time.OffsetDateTime;
import java.util.*;

/** Typed API request models. */
public final class HistoryRequests {
    private HistoryRequests() {}

    public record Filter(
            String actor,
            String action,
            String outcome,
            OffsetDateTime from,
            OffsetDateTime to,
            UUID requestId,
            UUID id,
            UUID cursor,
            Integer limit) {}
}
