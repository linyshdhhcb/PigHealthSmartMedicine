package com.linyi.pighealth.clinical.vo;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

public record CaseDiseaseView(UUID roundId, UUID confirmationNoteId, List<Option> options, List<Assessment> history) {
    public record Option(UUID id, String title, String category, String code, int revision) {}
    public record Assessment(UUID id, UUID roundId, int roundNo, int revision, String classification, UUID catalogRevisionId,
       String title, String category, UUID confirmationNoteId, String reason, OffsetDateTime createdAt) {}
}
