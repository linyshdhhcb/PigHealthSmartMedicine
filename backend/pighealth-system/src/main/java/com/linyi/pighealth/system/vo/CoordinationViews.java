package com.linyi.pighealth.system.vo;

import java.time.OffsetDateTime;
import java.util.UUID;

public final class CoordinationViews {
    private CoordinationViews() {}
    public record Managed(UUID id, String name, String status) {}
    public record Change(UUID id, UUID farm, String name, String action, String status, String reason,
                         String reply, OffsetDateTime createdAt, boolean mine, long farmVersion) {}
    public record Work(UUID id, String kind, UUID assignee, UUID source, long version, String status) {}
    public record Transfer(UUID id, UUID work, UUID recipient, String login, String kind, UUID manager,
                           String reason, String status, OffsetDateTime expiresAt, OffsetDateTime dueAt, boolean mine) {}
    public record Impact(UUID id, String kind, OffsetDateTime dueAt, String pen, String candidates,
                         String role, String areas) {}
    public record Step(long seq, OffsetDateTime happenedAt, String status, Integer round, String login,
                       OffsetDateTime dueAt) {}
}
