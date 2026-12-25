package com.linyi.pighealth.clinical;

import static com.linyi.pighealth.system.ApiError.*;

import com.linyi.pighealth.system.Access;
import com.linyi.pighealth.system.ApiError;

import com.linyi.pighealth.clinical.mapper.PreventionServiceMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.*;

@Service
@Transactional
public class PreventionService {
    record Target(UUID penId, long locationVersion, int count, UUID prescriptionId) {}

    record Plan(
            String code,
            String title,
            UUID batchId,
            String reviewRequired,
            OffsetDateTime windowStart,
            OffsetDateTime windowEnd,
            boolean medicated,
            List<Target> targets) {}

    record Action(
            UUID memberId,
            Integer completed,
            String reason,
            OffsetDateTime occurredAt,
            UUID penId,
            long locationVersion,
            UUID prescriptionId,
            OffsetDateTime windowStart,
            OffsetDateTime windowEnd) {}

    private final Access access;
    private final PreventionServiceMapper mapper;

    PreventionService(Access access, PreventionServiceMapper mapper) {
        this.access = access;
        this.mapper = mapper;
    }

    private Map<String,Object> oneRows(List<Map<String,Object>> rows) {
        return rows.stream().findFirst().orElseThrow(() -> new ApiError(404, "NOT_FOUND"));
    }

    public Object list(UUID farm, UUID id) {
        var scope = access.farm(farm, false);
        var actor = scope.user().id();
        var rows =
                mapper.findTargets(actor, scope.manager(), farm, id);
        if (id == null) return rows;
        require(!rows.isEmpty(), 404, "NOT_FOUND");
        var row = rows.getFirst();
        row.put(
                "history",
                mapper.findTargetHistory(id, scope.manager() || Boolean.TRUE.equals(row.get("vet")), actor, (int) row.get("revision")));
        if (Boolean.TRUE.equals(row.get("vet")))
            row.put(
                    "eligiblePenIds",
                    mapper.findEligiblePens(id, actor));
        if (scope.manager())
            row.put(
                    "workers",
                    mapper.findWorkers(id));
        if (scope.manager()
                && Boolean.FALSE.equals(row.get("ownerActive"))
                && !Set.of("DRAFT", "CLOSED", "CANCELLED").contains(row.get("status"))) {
            row.put(
                    "successors",
                    mapper.findSuccessors((UUID) row.get("planId"), actor));
        }
        return row;
    }

    record Handover(UUID memberId, String reason, Map<UUID, Long> versions) {}

    public UUID handover(UUID farm, UUID id, Handover input) {
        var scope = access.farm(farm, true);
        scope.manage();
        access.requireWeb(scope.user());
        UUID manager = scope.user().id();
        String reason = field(input.reason(), 240);
        return access.command(
                scope.user(),
                farm,
                input,
                reason,
                () -> {
                    var plan =
                            oneRows(mapper.lockPlan(farm, id));
                    require(
                            (long) plan.get("row_version") == access.version(),
                            412,
                            "VERSION_MISMATCH");
                    var targets =
                            mapper.lockOpenTargets(id);
                    require(
                            !targets.isEmpty()
                                    && input.versions() != null
                                    && targets.size() == input.versions().size()
                                    && targets.stream()
                                            .allMatch(
                                                    t ->
                                                            t.get("row_version")
                                                                    .equals(
                                                                            input.versions()
                                                                                    .get(
                                                                                            t.get(
                                                                                                    "id")))),
                            412,
                            "VERSION_MISMATCH");
                    var candidates =
                            mapper.findSuccessorCandidate(farm, id, input.memberId(), manager);
                    require(candidates.size() == 1, 409, "PREVENTION_HANDOVER_UNAVAILABLE");
                    var next = candidates.getFirst();
                    mapper.insertHandover(farm, id, (UUID) plan.get("owner_vet_id"), next, manager, reason, access.version());
                    mapper.transferOwner(next, id);
                    mapper.holdTargets(id);
                    for (var target : targets) route((UUID) target.get("id"), next, "VET");
                    return id;
                });
    }

    private void window(OffsetDateTime start, OffsetDateTime end) {
        require(
                start != null
                        && end != null
                        && start.isBefore(end)
                        && end.isAfter(OffsetDateTime.now()),
                422,
                "INVALID_WINDOW");
    }

    private void validate(
            UUID farm,
            UUID actor,
            UUID batch,
            Target t,
            boolean medicated,
            OffsetDateTime start,
            OffsetDateTime end,
            String title,
            UUID current) {
        require(
                t != null
                        && t.count() > 0
                        && t.penId() != null
                        && medicated == (t.prescriptionId() != null),
                422,
                "INVALID_TARGET");
        require(
                mapper.hasVetArea(farm, t.penId(), actor),
                403,
                "ACTION_FORBIDDEN");
        require(
                mapper.hasCurrentPosition(farm, batch, t.penId(), t.count(), t.locationVersion()),
                409,
                "POSITION_CHANGED");
        require(
                !mapper.hasOverlappingTarget(farm, batch, t.penId(), title, end, start, current),
                409,
                "PREVENTION_CONFLICT");
        if (medicated) {
            require(
                    mapper.hasValidPrescription(t.prescriptionId(), farm, batch, t.penId(), actor, t.locationVersion(), end),
                    409,
                    "RX_INVALID");
            require(
                    !mapper.hasUsedPrescription(t.prescriptionId()),
                    409,
                    "PREVENTION_CONFLICT");
        }
    }

    public UUID create(UUID farm, Plan p) {
        var user = access.farm(farm, true).user();
        access.requireWeb(user);
        return access.command(
                user,
                farm,
                p,
                null,
                () -> {
                    window(p.windowStart(), p.windowEnd());
                    String title = field(p.title(), 100);
                    require(
                            p.targets() != null
                                    && !p.targets().isEmpty()
                                    && p.targets().size() <= 100,
                            422,
                            "INVALID_TARGET");
                    require(
                            !mapper.hasPlanCode(farm, p.batchId(), code(p.code())),
                            409,
                            "PREVENTION_CONFLICT");
                    Set<UUID> pens = new HashSet<>();
                    for (var t : p.targets()) {
                        require(t != null && pens.add(t.penId()), 422, "INVALID_TARGET");
                        validate(
                                farm,
                                user.id(),
                                p.batchId(),
                                t,
                                p.medicated(),
                                p.windowStart(),
                                p.windowEnd(),
                                title,
                                null);
                    }
                    UUID id =
                            mapper.insertPlan(farm, p.batchId(), code(p.code()), title, field(p.reviewRequired(), 500), user.id(), p.medicated());
                    for (var t : p.targets()) {
                        mapper.insertTarget(farm, id, t.penId(), t.locationVersion(), t.count(), p.windowStart(), p.windowEnd(), t.prescriptionId());
                    }
                    return id;
                });
    }

    private void route(UUID id, UUID actor, String role) {
        mapper.routeWork(role, actor, id);
    }

    public UUID confirm(UUID farm, UUID id, boolean cancel) {
        var u = access.farm(farm, true).user();
        access.requireWeb(u);
        return access.command(
                u,
                farm,
                id,
                null,
                () -> {
                    var p =
                            oneRows(mapper.findOwnedPlan(farm, id, u.id()));
                    require(
                            (long) p.get("row_version") == access.version(),
                            412,
                            "VERSION_MISMATCH");
                    require("DRAFT".equals(p.get("status")), 409, "INVALID_TRANSITION");
                    var targets =
                            mapper.findPlanTargets(id);
                    for (var t : targets) {
                        require((boolean) t.get("vet_ok"), 403, "ACTION_FORBIDDEN");
                        if (!cancel) require(t.get("blocked") == null, 409, "PREVENTION_CONFLICT");
                    }
                    mapper.updatePlanStatus(cancel ? "CANCELLED" : "CONFIRMED", id);
                    mapper.updatePlanTargets(cancel ? "CANCELLED" : "READY", cancel ? "DRAFT_CANCELLED" : null, id);
                    if (!cancel) for (var t : targets) route((UUID) t.get("id"), null, "WORKER");
                    return id;
                });
    }

    public UUID change(UUID farm, UUID id, String action, Action a) {
        var scope = access.farm(farm, true);
        var u = scope.user();
        if (!action.equals("feedback")) access.requireWeb(u);
        return access.command(
                u,
                farm,
                a,
                null,
                () -> {
                    oneRows(mapper.lockTarget(farm, id));
                    var t =
                            oneRows(mapper.findTargetState(farm, id));
                    var actor = u.id();
                    var vet = (UUID) t.get("owner_vet_id");
                    var status = (String) t.get("status");
                    var plan = (UUID) t.get("plan_id");
                    boolean medicated = (boolean) t.get("medicated");
                    int remaining = (int) t.get("target_count") - (int) t.get("completed");
                    if (action.equals("assign")) scope.manage();
                    else if (action.equals("feedback"))
                        require(
                                actor.equals(t.get("assignee_id"))
                                        && mapper.hasWorkerArea(actor, (UUID) t.get("pen_id")),
                                403,
                                "ACTION_FORBIDDEN");
                    else
                        require(
                                actor.equals(vet) && (boolean) t.get("vet_ok"),
                                403,
                                "ACTION_FORBIDDEN");
                    require(
                            (long) t.get("row_version") == access.version(),
                            412,
                            "VERSION_MISMATCH");
                    require(
                            "CONFIRMED".equals(t.get("plan_status"))
                                    && !Set.of("CLOSED", "CANCELLED").contains(status),
                            409,
                            "INVALID_TRANSITION");
                    switch (action) {
                        case "assign" -> {
                            require(
                                    status.equals("READY")
                                            && t.get("blocked") == null
                                            && (boolean) t.get("vet_ok"),
                                    409,
                                    "PREVENTION_CONFLICT");
                            UUID worker =
                                    (UUID)
                                            oneRows(mapper.findWorker(farm, a.memberId(), (UUID) t.get("pen_id")))
                                                    .get("account_id");
                            if (medicated)
                                require(
                                        mapper.hasWorkerPrescription((UUID) t.get("prescription_id"), worker),
                                        409,
                                        "RX_INVALID");
                            mapper.assignTarget(worker, id);
                            mapper.insertAssignment(farm, id, (int) t.get("revision"), actor, worker);
                            route(id, worker, "WORKER");
                        }
                        case "feedback" -> {
                            require(
                                    status.equals("ASSIGNED")
                                            && t.get("blocked") == null
                                            && (boolean) t.get("vet_ok"),
                                    409,
                                    "PREVENTION_CONFLICT");
                            require(
                                    a.completed() != null
                                            && a.completed() >= 0
                                            && a.completed() <= remaining,
                                    422,
                                    "INVALID_TARGET");
                            var when = a.occurredAt();
                            require(
                                    when != null
                                            && !when.isAfter(OffsetDateTime.now())
                                            && mapper.hasAssignmentTime(id, when),
                                    422,
                                    "INVALID_TIME");
                            if (medicated && a.completed() > 0)
                                require(
                                        mapper.hasPrescriptionExecution((UUID) t.get("prescription_id"), actor, when),
                                        409,
                                        "RX_EXECUTION_REQUIRED");
                            boolean done = a.completed() == remaining;
                            String reason =
                                    done && (a.reason() == null || a.reason().isBlank())
                                            ? null
                                            : field(a.reason(), 500);
                            mapper.insertExecution(farm, id, (int) t.get("revision"), actor, a.completed(), reason, when);
                            mapper.updateCompletion(a.completed(), done ? "REVIEW" : "HOLD", reason, id);
                            route(id, vet, "VET");
                        }
                        case "reschedule" -> {
                            require(remaining > 0, 409, "INVALID_TRANSITION");
                            window(a.windowStart(), a.windowEnd());
                            validate(
                                    farm,
                                    actor,
                                    (UUID) t.get("batch_id"),
                                    new Target(
                                            a.penId(),
                                            a.locationVersion(),
                                            remaining,
                                            a.prescriptionId()),
                                    medicated,
                                    a.windowStart(),
                                    a.windowEnd(),
                                    (String) t.get("title"),
                                    id);
                            require(
                                    mapper.hasEligiblePosition(id, actor, a.penId()),
                                    409,
                                    "PREVENTION_CONFLICT");
                            mapper.rescheduleTarget(a.penId(), a.locationVersion(), a.windowStart(), a.windowEnd(), a.prescriptionId(), field(a.reason(), 500), id);
                            route(id, null, "WORKER");
                        }
                        case "review", "cancel" -> {
                            boolean cancel = action.equals("cancel");
                            require(
                                    cancel
                                            ? remaining > 0
                                            : status.equals("REVIEW") && remaining == 0,
                                    409,
                                    "INVALID_TRANSITION");
                            String note = field(a.reason(), 500);
                            mapper.reviewTarget(cancel ? "CANCELLED" : "CLOSED", note, cancel, id);
                            mapper.closeWork(cancel ? "CANCELLED" : "DONE", id);
                            mapper.closePlanWhenFinished(plan);
                        }
                        default -> throw new ApiError(400, "INVALID_REQUEST");
                    }
                    return id;
                });
    }

    @org.springframework.scheduling.annotation.Scheduled(
            fixedDelayString = "${pighealth.prevention.interval-ms:30000}",
            initialDelay = 12000)
    public void tick() {
        var trace = UUID.randomUUID();
        mapper.setTrace(trace.toString());
        for (var row :
                mapper.lockBlockedTargets()) {
            UUID id = (UUID) row.get("id");
            if (Set.of("HOLD", "REVIEW").contains(row.get("status"))) {
                route(id, (UUID) row.get("owner_vet_id"), "VET");
                continue;
            }
            mapper.holdTarget((String) row.get("blocked"), id);
            route(id, (UUID) row.get("owner_vet_id"), "VET");
            mapper.insertHoldAudit((UUID) row.get("farm_id"), id, (String) row.get("blocked"), trace);
        }
    }
}
