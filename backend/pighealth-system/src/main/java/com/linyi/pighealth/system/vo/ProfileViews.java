package com.linyi.pighealth.system.vo;

import java.time.OffsetDateTime;
import java.util.UUID;

public final class ProfileViews {
    private ProfileViews() {}
    public record Profile(UUID accountId, String login, String displayName, String realName, String phone,
                          String email, OffsetDateTime emailVerifiedAt, String bio, String avatarData,
                          long rowVersion, OffsetDateTime updatedAt, boolean emailVerificationEnabled) {}
    public record Delivery(int expiresInSeconds, int retryAfterSeconds) {}
}
