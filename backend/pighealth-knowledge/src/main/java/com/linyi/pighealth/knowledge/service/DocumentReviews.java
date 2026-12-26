package com.linyi.pighealth.knowledge.service;

import com.linyi.pighealth.knowledge.dto.DocumentReviewRequests.Assignment;
import com.linyi.pighealth.knowledge.dto.DocumentReviewRequests.Decision;

import com.linyi.pighealth.knowledge.storage.KnowledgeStorage;

import static com.linyi.pighealth.system.exception.ApiError.*;

import com.linyi.pighealth.system.security.Access;
import com.linyi.pighealth.system.exception.ApiError;

import org.springframework.http.*;
import com.linyi.pighealth.knowledge.mapper.DocumentReviewsMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.*;

@Service
@Transactional
public class DocumentReviews {


    private final DocumentReviewsMapper mapper;
    private final KnowledgeService library;
    private final KnowledgeStorage storage;
    private final Access access;

    public DocumentReviews(
            DocumentReviewsMapper mapper, KnowledgeService library, KnowledgeStorage storage, Access access) {
        this.mapper = mapper;
        this.library = library;
        this.storage = storage;
        this.access = access;
    }

    private Map<String,Object> oneRows(List<Map<String,Object>> rows) {
        return rows.stream().findFirst().orElseThrow(() -> new ApiError(404, "NOT_FOUND"));
    }

    public Object reviewers(UUID farm, UUID id) {
        var actor = library.manager(farm, false);
        return mapper.findReviewers(farm, id, actor.id());
    }

    public UUID assign(UUID farm, UUID id, Assignment input) {
        var actor = library.manager(farm, true);
        return access.command(
                actor,
                farm,
                input,
                null,
                () -> {
                    // Lock the source before the revision, in the same order as publication.
                    if (input.renewalUntil() != null)
                        require(!mapper.lockRenewalSource(farm, id).isEmpty(), 404, "NOT_FOUND");
                    var r =
                            oneRows(mapper.lockReviewRevision(farm, id));
                    require(
                            (long) r.get("row_version") == access.version(),
                            412,
                            "VERSION_MISMATCH");
                    boolean renewal = input.renewalUntil() != null;
                    boolean expired = Boolean.TRUE.equals(r.get("expired"));
                    require(renewal == expired, 409, "RENEWAL_REQUIRED");
                    require(Set.of("PENDING_REVIEW", "IN_REVIEW", "RETURNED", "ARCHIVED").contains(r.get("status"))
                                    || renewal && Set.of("PUBLISHED", "APPROVED").contains(r.get("status")),
                            409, "INVALID_TRANSITION");
                    if (renewal)
                        require(!input.renewalUntil().isBefore(java.time.LocalDate.now(java.time.ZoneId.of("Asia/Shanghai"))),
                                422, "INVALID_DEADLINE");
                    require(
                            input.expiresAt() != null
                                    && input.expiresAt().isAfter(OffsetDateTime.now()),
                            422,
                            "INVALID_DEADLINE");
                    require(
                            !actor.id().equals(input.reviewerId())
                                    && !r.get("submitted_by").equals(input.reviewerId()),
                            403,
                            "SELF_REVIEW");
                    var grant =
                            oneRows(mapper.findReviewerGrant(input.reviewerId(), farm));
                    if (renewal) mapper.retireExpired(id);
                    mapper.cancelPriorWork(id);
                    mapper.revokeAssignments(id);
                    var assignment =
                            mapper.insertAssignment(farm, id, input.reviewerId(), (UUID) grant.get("grant_id"), actor.id(), input.expiresAt(), input.renewalUntil(), (String) r.get("audience"), (String) r.get("report_digest"), (String) r.get("manifest_digest"));
                    mapper.markInReview(id);
                    mapper.insertReviewWork(farm == null ? "PERSONAL" : "FARM", farm, assignment, farm == null ? "公共文档专业复核" : "私有文档专业复核", input.reviewerId(), input.expiresAt());
                    return assignment;
                });
    }

    public Object mine() {
        var u = access.current();
        access.requireWeb(u);
        return mapper.findMine(u.id(), u.spaceId());
    }

    private Map<String, Object> assigned(Access.User u, UUID id) {
        return oneRows(mapper.findAssigned(u.id(), u.spaceId(), id));
    }

    public Object materials(UUID id) {
        var u = access.current();
        access.requireWeb(u);
        var row = assigned(u, id);
        row.putAll(
                oneRows(mapper.findArtifact((UUID) row.get("revisionId"))));
        row.put(
                "chunks",
                mapper.findChunks((UUID) row.get("revisionId")));
        access.audit(u, (UUID) row.get("farmId"), "READ_REVIEW", id, null);
        return row;
    }

    public ResponseEntity<?> original(UUID id, boolean preview, String encoding) {
        var u = access.current();
        access.requireWeb(u);
        var q = assigned(u, id);
        var farm = (UUID) q.get("farmId");
        var bytes = storage.original(farm, (UUID) q.get("fileId"), (String) q.get("digest"));
        access.audit(u, farm, "DOWNLOAD_REVIEW", id, null);
        return OriginalFileResponse.build(id, (String) q.get("extension"), (String) q.get("digest"), bytes, preview, encoding);
    }

    public UUID decide(UUID id, Decision input) {
        var u = access.current();
        access.requireWeb(u);
        var row =
                oneRows(mapper.findAssignmentScope(id, u.id(), u.spaceId()));
        UUID farm = (UUID) row.get("farm_id");
        if (farm != null) access.farm(farm, true);
        return access.command(
                u,
                farm,
                input,
                null,
                () -> {
                    oneRows(mapper.lockRevision((UUID) row.get("revision_id")));
                    var q = assigned(u, id);
                    require(
                            access.version() == (long) q.get("rowVersion"),
                            412,
                            "VERSION_MISMATCH");
                    require(
                            q.get("manifestDigest").equals(input.manifestDigest())
                                    && q.get("reportDigest").equals(input.reportDigest()),
                            409,
                            "REVIEW_CHANGED");
                    String decision = field(input.decision(), 16);
                    require(
                            Set.of("APPROVE", "RETURN").contains(decision),
                            422,
                            "INVALID_DECISION");
                    var review =
                            mapper.insertDecision(id, (UUID) q.get("revisionId"), decision, field(input.reason(), 1000));
                    require(mapper.setRevisionStatus(decision.equals("APPROVE") ? "APPROVED" : "RETURNED",
                            id, (UUID) q.get("revisionId")) == 1, 409, "REVIEW_CHANGED");
                    mapper.closeWork(id);
                    return review;
                });
    }
}
