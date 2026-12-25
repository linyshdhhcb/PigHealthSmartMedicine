package com.linyi.pighealth.clinical.dto;

import static com.linyi.pighealth.system.exception.ApiError.*;
import java.time.OffsetDateTime;
import java.util.*;

/** Typed API request models. */
public final class ExecutionRequests {
    private ExecutionRequests() {}

    public record Input(
            UUID memberId,
            UUID recordId,
            String reason,
            String result,
            String completedItems,
            String actualTarget,
            OffsetDateTime occurredAt,
            Boolean complete,
            List<UUID> attachmentIds) {}
}
