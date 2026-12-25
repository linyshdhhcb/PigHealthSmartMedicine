package com.linyi.pighealth.clinical;

import static com.linyi.pighealth.system.ApiError.*;

import com.linyi.pighealth.system.Access;
import com.linyi.pighealth.system.ApiError;

import com.linyi.pighealth.clinical.mapper.PrescriptionServiceMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.*;

@Service
@Transactional
public class PrescriptionService {
    record Line(UUID medicineRevisionId, String requirements) {}

    record Draft(
            UUID incidentId,
            UUID targetPenId,
            UUID confirmationId,
            long locationVersion,
            UUID workerMemberId,
            String basis,
            String restrictions,
            OffsetDateTime validUntil,
            List<Line> lines) {}

    record Action(
            UUID reviewerMemberId,
            String reason,
            OffsetDateTime occurredAt,
            boolean targetChecked,
            boolean restrictionsChecked) {}

    record Lot(UUID medicineRevisionId, String lotNo) {}

    record Change(
            UUID reviewerMemberId,
            String reason,
            OffsetDateTime occurredAt,
            boolean targetChecked,
            boolean restrictionsChecked,
            List<Lot> lots) {
        Object commandInput() {
            // Keep receipts created before lot capture replayable.
            return lots == null || lots.isEmpty()
                    ? new Action(
                            reviewerMemberId,
                            reason,
                            occurredAt,
                            targetChecked,
                            restrictionsChecked)
                    : new Change(
                            reviewerMemberId,
                            reason,
                            occurredAt,
                            targetChecked,
                            restrictionsChecked,
                            lots.stream()
                                    .map(
                                            l ->
                                                    l == null || l.lotNo() == null
                                                            ? l
                                                            : new Lot(
                                                                    l.medicineRevisionId(),
                                                                    Base64.getEncoder()
                                                                            .encodeToString(
                                                                                    l.lotNo()
                                                                                            .getBytes(
                                                                                                    java
                                                                                                            .nio
                                                                                                            .charset
                                                                                                            .StandardCharsets
                                                                                                            .UTF_8))))
                                    .toList());
        }
    }

    private final Access access;
    private final PrescriptionServiceMapper mapper;

    PrescriptionService(Access access, PrescriptionServiceMapper mapper) {
        this.access = access;
        this.mapper = mapper;
    }

    private Map<String,Object> oneRows(List<Map<String,Object>> rows) {
        return rows.stream().findFirst().orElseThrow(() -> new ApiError(404, "NOT_FOUND"));
    }

    public Object list(UUID farm, UUID id) {
        UUID actor = access.farm(farm, false).user().id();
        var rows =
                mapper.findVisiblePrescriptions(actor, farm, id);
        if (id == null) return rows;
        require(!rows.isEmpty(), 404, "NOT_FOUND");
        var result = rows.getFirst();
        if (Boolean.TRUE.equals(result.get("author")))
            result.put(
                    "candidates",
                    mapper.findReviewerCandidates(id));
        return result;
    }

    public UUID create(UUID farm, UUID caseId, Draft d) {
        var user = access.farm(farm, true).user();
        access.requireWeb(user);
        return access.command(
                user,
                farm,
                d,
                null,
                () -> {
                    require(
                            d.lines() != null
                                    && !d.lines().isEmpty()
                                    && d.lines().size() <= 20
                                    && d.validUntil() != null
                                    && d.validUntil().isAfter(OffsetDateTime.now()),
                            422,
                            "INVALID_PRESCRIPTION");
                    var target =
                            oneRows(mapper.findDraftTarget(d.confirmationId(), d.targetPenId(), d.locationVersion(), d.workerMemberId(), farm, caseId, user.id(), d.incidentId()));
                    require(
                            (long) target.get("row_version") == access.version(),
                            412,
                            "VERSION_MISMATCH");
                    require(
                            Boolean.TRUE.equals(
                                    mapper.noOpenPrescription(caseId, d.incidentId())),
                            409,
                            "RX_OPEN");
                    UUID id =
                            mapper.insertPrescription(farm, caseId, (UUID) target.get("current_round_id"), d.incidentId(), d.confirmationId(), d.locationVersion(), user.id(), (UUID) target.get("account_id"), field(d.basis(), 1000), field(d.restrictions(), 1000), d.validUntil(), (UUID) target.get("pen_id"), (String) target.get("snapshot"));
                    Set<UUID> seen = new HashSet<>();
                    for (Line l : d.lines()) {
                        require(
                                l != null
                                        && l.medicineRevisionId() != null
                                        && seen.add(l.medicineRevisionId()),
                                422,
                                "INVALID_PRESCRIPTION");
                        require(
                                mapper.insertLine(farm, id, field(l.requirements(), 1000), l.medicineRevisionId())
                                        == 1,
                                409,
                                "MEDICINE_CHANGED");
                    }
                    touch(caseId, id);
                    return id;
                });
    }

    private void touch(Object caseId, UUID id) {
        mapper.bumpCaseVersion((UUID) caseId);
        mapper.notifyCase("RX_" + id + "_" + UUID.randomUUID(), (UUID) caseId);
    }

    private void task(UUID farm, UUID id, Object pen, Object account, boolean review, Object due) {
        mapper.upsertPrescriptionWork(farm, review ? "RX_REVIEW" : "RX_EXECUTION", id, review ? "处方独立复核" : "用药执行核对", (UUID) account, review ? "VET" : "WORKER", (UUID) pen, (java.sql.Timestamp) due);
    }

    private void finish(UUID id, String status) {
        mapper.finishWork(status, id);
    }

    private Set<Lot> checkedLots(UUID prescription, List<Lot> lots) {
        if (lots == null || lots.isEmpty()) return Set.of();
        require(lots.size() <= 100, 422, "INVALID_LOTS");
        var expected =
                new HashSet<>(
                        mapper.findMedicineIds(prescription));
        var seen = new HashSet<Lot>();
        for (var lot : lots) {
            require(
                    lot != null
                            && expected.contains(lot.medicineRevisionId())
                            && lot.lotNo() != null
                            && !lot.lotNo().isBlank()
                            && lot.lotNo().length() <= 80
                            && lot.lotNo().codePoints().noneMatch(Character::isISOControl),
                    422,
                    "INVALID_LOTS");
            require(
                    seen.add(new Lot(lot.medicineRevisionId(), lot.lotNo().strip())),
                    422,
                    "INVALID_LOTS");
        }
        return seen;
    }

    private void saveLots(UUID prescription, Set<Lot> seen) {
        for (var lot : seen)
            mapper.insertLot(prescription, lot.medicineRevisionId(), lot.lotNo());
    }

    public UUID change(UUID farm, UUID id, String action, Change a) {
        var user = access.farm(farm, true).user();
        boolean execution = Set.of("execute", "block").contains(action);
        if (!execution) access.requireWeb(user);
        return access.command(
                user,
                farm,
                a.commandInput(),
                null,
                () -> {
                    require(
                            action.equals("execute") || a.lots() == null || a.lots().isEmpty(),
                            422,
                            "INVALID_LOTS");
                    mapper.lockMedicines(farm, id);
                    oneRows(mapper.lockPrescription(farm, id));
                    var p = oneRows(mapper.findPrescriptionState(farm, id));
                    UUID actor = user.id();
                    Object pen = p.get("pen_id"),
                            author = p.get("author_id"),
                            reviewer = p.get("reviewer_id"),
                            due = p.get("valid_until");
                    String status = (String) p.get("status"), blocked = (String) p.get("blocked");
                    boolean review = Set.of("approve", "return").contains(action);
                    if (execution)
                        require(
                                actor.equals(p.get("worker_id")) && (boolean) p.get("worker_ok"),
                                403,
                                "ACTION_FORBIDDEN");
                    else if (review)
                        require(
                                !actor.equals(author)
                                        && actor.equals(reviewer)
                                        && (boolean) p.get("reviewer_ok"),
                                403,
                                "ACTION_FORBIDDEN");
                    else if (Set.of("withdraw", "release").contains(action))
                        require(
                                !mapper.findCustodian(id, actor)
                                        .isEmpty(),
                                403,
                                "ACTION_FORBIDDEN");
                    else
                        require(
                                actor.equals(author) && (boolean) p.get("case_ok"),
                                403,
                                "ACTION_FORBIDDEN");
                    require(
                            access.version() == (long) p.get("row_version"),
                            412,
                            "VERSION_MISMATCH");
                    String next;
                    String reason = null;
                    switch (action) {
                        case "submit", "assign-reviewer" -> {
                            require(
                                    status.equals(action.equals("submit") ? "DRAFT" : "PENDING"),
                                    409,
                                    "INVALID_TRANSITION");
                            require(
                                    blocked == null || "REVIEWER_REQUIRED".equals(blocked),
                                    409,
                                    "RX_INVALID");
                            if (a.reviewerMemberId() != null) {
                                reviewer =
                                        oneRows(mapper.findReviewer(farm, a.reviewerMemberId(), (UUID) pen))
                                                .get("account_id");
                                require(!author.equals(reviewer), 403, "SELF_REVIEW");
                                task(farm, id, pen, reviewer, true, due);
                            } else require(action.equals("submit"), 422, "REVIEWER_REQUIRED");
                            next = "PENDING";
                        }
                        case "approve", "return" -> {
                            require(status.equals("PENDING"), 409, "INVALID_TRANSITION");
                            boolean approve = action.equals("approve");
                            if (approve) require(blocked == null, 409, "RX_INVALID");
                            reason = field(a.reason(), 500);
                            mapper.insertReview(farm, id, (UUID) author, (UUID) reviewer, approve ? "APPROVE" : "RETURN", reason);
                            finish(id, "DONE");
                            if (approve) task(farm, id, pen, p.get("worker_id"), false, due);
                            next = approve ? "ACTIVE" : "RETURNED";
                        }
                        case "withdraw" -> {
                            require(
                                    Set.of("DRAFT", "PENDING", "ACTIVE", "PAUSED").contains(status),
                                    409,
                                    "INVALID_TRANSITION");
                            reason = field(a.reason(), 500);
                            finish(id, "CANCELLED");
                            next = "WITHDRAWN";
                        }
                        case "execute", "block", "release" -> {
                            boolean release = action.equals("release"),
                                    execute = action.equals("execute");
                            require(
                                    status.equals(release ? "EXECUTED" : "ACTIVE"),
                                    409,
                                    "INVALID_TRANSITION");
                            if (execute) {
                                require(blocked == null, 409, "RX_INVALID");
                                require(
                                        a.targetChecked() && a.restrictionsChecked(),
                                        422,
                                        "RX_CHECK_REQUIRED");
                            }
                            var lots = checkedLots(id, a.lots());
                            var time = execution ? a.occurredAt() : OffsetDateTime.now();
                            require(
                                    time != null
                                            && !time.isAfter(OffsetDateTime.now())
                                            && Boolean.TRUE.equals(
                                                    mapper.checkReviewTime(time, id)),
                                    422,
                                    "INVALID_TIME");
                            mapper.insertEvent(farm, id, actor, action.toUpperCase(Locale.ROOT), field(a.reason(), 1000), time);
                            if (execute) saveLots(id, lots);
                            if (action.equals("block")) reason = "EXECUTION_BLOCKED";
                            next = release ? "RELEASED" : execute ? "EXECUTED" : "PAUSED";
                            finish(id, execute ? "DONE" : "CANCELLED");
                        }
                        default -> throw new ApiError(400, "INVALID_REQUEST");
                    }
                    mapper.transitionPrescription(next, (UUID) reviewer, reason, id);
                    if (!"PAUSED".equals(next)) touch(p.get("case_id"), id);
                    return id;
                });
    }
}
