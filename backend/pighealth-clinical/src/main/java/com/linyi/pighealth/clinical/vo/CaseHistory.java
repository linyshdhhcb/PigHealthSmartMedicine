package com.linyi.pighealth.clinical.vo;

import java.time.OffsetDateTime;
import java.util.UUID;

public final class CaseHistory {
    private CaseHistory() {}
    public record Related(UUID id, String caseNo) {}
    public record Execution(UUID taskId, int revision, int ordinal, String action, OffsetDateTime occurredAt) {}
}
