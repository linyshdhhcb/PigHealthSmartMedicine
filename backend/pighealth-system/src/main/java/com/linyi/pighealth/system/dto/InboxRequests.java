package com.linyi.pighealth.system.dto;

import static com.linyi.pighealth.system.exception.ApiError.*;
import java.time.OffsetDateTime;
import java.util.*;

/** Typed API request models. */
public final class InboxRequests {
    private InboxRequests() {}

    public record Query(String status, OffsetDateTime dueBefore, UUID cursor, Integer limit) {}

    public record Duty(
            String title,
            UUID memberId,
            UUID penId,
            String role,
            String priority,
            OffsetDateTime dueAt,
            String reason) {}
}
