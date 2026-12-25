package com.linyi.pighealth.clinical.dto;
import java.util.UUID;

public final class CaseDiseaseRequests {
    private CaseDiseaseRequests() {}
    public record Register(UUID roundId, int expectedRevision, String classification,
            UUID catalogRevisionId, UUID confirmationNoteId, String reason) {}
}
