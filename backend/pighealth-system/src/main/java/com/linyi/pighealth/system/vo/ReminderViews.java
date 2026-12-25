package com.linyi.pighealth.system.vo;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

public final class ReminderViews {
    private ReminderViews() {}
    public record Subscription(UUID id, String channel) {}
    public record DeliveryRow(UUID id, String state, int attempt, int retries, String lastError,
                              OffsetDateTime createdAt, OffsetDateTime nextAt, OffsetDateTime sentAt,
                              OffsetDateTime failedAt, UUID notificationId) {}
    public record Delivery(UUID id, String state, int attempt, int retries, String lastError,
                           OffsetDateTime createdAt, OffsetDateTime nextAt, OffsetDateTime sentAt,
                           OffsetDateTime failedAt, boolean retryable) {}
    public record Channel(String channel, boolean configured, boolean eligible, UUID subscriptionId,
                          List<Delivery> items) {}
    public record RetryRow(UUID notificationId, UUID accountId, String channel, String lastError) {}
    public record Job(UUID id, UUID recipient, UUID notification, String channel, int attempt,
                      int windowStart, boolean recovered) {}
}
