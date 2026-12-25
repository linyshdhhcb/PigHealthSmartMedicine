package com.linyi.pighealth.knowledge;

import static com.linyi.pighealth.system.ApiError.*;

import com.linyi.pighealth.system.Access;
import com.linyi.pighealth.system.ApiError;

import com.linyi.pighealth.knowledge.mapper.CatalogMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.*;

@Service
@Transactional
public class Catalog {
    record Citation(UUID buildId, UUID chunkId) {}

    record Input(
            String kind,
            String code,
            String category,
            String title,
            String aliases,
            String summary,
            String cautions,
            UUID reviewerId,
            OffsetDateTime expiresAt,
            List<Citation> evidence) {}

    record Decision(String decision, String reason) {}

    private final CatalogMapper mapper;
    private final Access access;

    Catalog(CatalogMapper mapper, Access access) {
        this.mapper = mapper;
        this.access = access;
    }

    private Map<String,Object> oneRows(List<Map<String,Object>> rows) {
        return rows.stream().findFirst().orElseThrow(() -> new ApiError(404, "NOT_FOUND"));
    }

    public Object list(UUID farm, String kind, UUID id) {
        if (farm == null) {
            access.platform();
            return mapper.findPlatformCatalog();
        }
        var user = access.farm(farm, false).user();
        if (id == null)
            return mapper.findPublishedCatalog(kind);
        var detail = oneRows(mapper.findPublishedDetail(kind, id));
        access.audit(user, farm, "READ_CATALOG", id, null);
        return detail;
    }

    public Object reviewers() {
        var admin = access.platform();
        return mapper.findReviewers(admin.id());
    }

    public Object evidence(String query) {
        access.platform();
        String term = field(query, 240);
        return mapper.findEvidence(term);
    }

    public Object tasks() {
        var user = access.current();
        access.requireWeb(user);
        return mapper.findTasks(user.id());
    }

    public UUID submit(UUID entry, Input input) {
        var admin = access.platform();
        return access.command(
                admin,
                null,
                input,
                null,
                () -> {
                    String kind = code(input.kind()), code = code(input.code());
                    require(Set.of("DISEASE", "MEDICINE").contains(kind), 422, "INVALID_CODE");
                    require(!admin.id().equals(input.reviewerId()), 403, "SELF_REVIEW");
                    require(
                            input.expiresAt() != null
                                    && input.expiresAt().isAfter(OffsetDateTime.now()),
                            422,
                            "INVALID_DEADLINE");
                    var grant =
                            oneRows(mapper.findReviewerGrant(input.reviewerId()));
                    require(
                            input.evidence() != null
                                    && !input.evidence().isEmpty()
                                    && input.evidence().size() <= 10
                                    && !input.evidence().contains(null),
                            422,
                            "EVIDENCE_REQUIRED");
                    UUID owner = entry;
                    int revision = 1;
                    if (owner == null) {
                        owner =
                                mapper.insertEntry(kind, code);
                    } else {
                        oneRows(mapper.lockEntry(owner, kind, code));
                        var latest =
                                oneRows(mapper.findLatestRevision(owner));
                        revision = (int) latest.get("revision") + 1;
                        require(access.version() == revision - 1, 412, "VERSION_MISMATCH");
                        mapper.cancelReviewWork(owner);
                        mapper.archivePreviousReview(owner);
                    }
                    UUID category =
                            mapper.upsertCategory(kind, field(input.category(), 60));
                    UUID id =
                            mapper.insertCatalogRevision(kind, owner, revision, category, field(input.title(), 120), input.aliases() == null || input.aliases().isBlank() ? "" : field(input.aliases(), 240), field(input.summary(), 2000), field(input.cautions(), 1000), admin.id(), input.reviewerId(), (UUID) grant.get("grant_id"), input.expiresAt());
                    for (var c : input.evidence())
                        require(
                                mapper.insertEvidence(id, c.buildId(), c.chunkId())
                                        == 1,
                                409,
                                "EVIDENCE_CHANGED");
                    mapper.insertReviewWork(id, input.reviewerId(), input.expiresAt());
                    return id;
                });
    }

    public UUID change(UUID id, String action, Decision input) {
        boolean review = action.equals("review");
        var actor = review ? access.current() : access.platform();
        access.requireWeb(actor);
        String reason = field(input.reason(), review ? 1000 : 240);
        return access.command(
                actor,
                null,
                input,
                reason,
                () -> {
                    var entry =
                            oneRows(mapper.lockRevisionEntry(id))
                                    .get("id");
                    var row =
                            oneRows(mapper.lockRevision(id));
                    require(
                            access.version() == (long) row.get("row_version"),
                            412,
                            "VERSION_MISMATCH");
                    if (review) {
                        oneRows(mapper.findAuthorizedReview(id, actor.id()));
                        String decision = code(input.decision());
                        require(
                                Set.of("APPROVE", "RETURN").contains(decision),
                                422,
                                "INVALID_DECISION");
                        mapper.recordReview(decision.equals("APPROVE") ? "APPROVED" : "RETURNED", reason, id);
                        mapper.completeReviewWork(id);
                    } else if (action.equals("publish")) {
                        require("APPROVED".equals(row.get("status")), 409, "INVALID_TRANSITION");
                        mapper.lockEvidenceSources(id);
                        require(
                                Boolean.TRUE.equals(
                                        oneRows(mapper.findCatalogValidity(id))
                                                .get("valid")),
                                409,
                                "EVIDENCE_CHANGED");
                        mapper.archivePreviousPublished((UUID) entry);
                        mapper.publishCatalog(reason, id);
                    } else {
                        require("PUBLISHED".equals(row.get("status")), 409, "INVALID_TRANSITION");
                        mapper.withdrawCatalog(reason, id);
                    }
                    return id;
                });
    }
}
