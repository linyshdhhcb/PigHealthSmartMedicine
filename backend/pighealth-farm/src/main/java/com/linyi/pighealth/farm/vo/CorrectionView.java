package com.linyi.pighealth.farm.vo;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

public record CorrectionView(String currentValue, long rowVersion, List<Change> history) {
    public record Target(UUID owner, String currentValue, long rowVersion) {}
    public record Change(String previousValue, String replacement, String reason,
                         String actor, OffsetDateTime createdAt) {}
}
