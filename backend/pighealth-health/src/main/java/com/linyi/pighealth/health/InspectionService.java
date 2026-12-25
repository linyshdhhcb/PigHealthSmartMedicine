package com.linyi.pighealth.health;

import static com.linyi.pighealth.system.ApiError.*;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.*;

@Service
@Transactional
public class InspectionService {
    record Plan(
            String name,
            UUID batchId,
            UUID penId,
            UUID memberId,
            OffsetDateTime firstAt,
            int cadenceDays,
            int deadlineMinutes,
            List<String> checklist) {}

    record Action(UUID memberId, String reason) {}

    private final FieldStore store;
    private final InspectionDispatch dispatch;

    InspectionService(FieldStore store, InspectionDispatch dispatch) {
        this.store = store;
        this.dispatch = dispatch;
    }

    public Object plans(UUID farm) {
        store.access.farm(farm, false).manage();
        return store.inspectionServiceMapper.findPlans(farm);
    }

    public UUID plan(UUID farm, Plan body) {
        var s = store.access.farm(farm, true);
        s.manage();
        return store.access.command(
                s.user(),
                farm,
                store.encode(body),
                null,
                () -> {
                    var checks = validate(farm, body);
                    UUID id =
                            store.inspectionServiceMapper.insertPlan(field(body.name(), 60), body.batchId(), body.penId(), body.memberId(), store.encode(checks), body.cadenceDays(), body.deadlineMinutes(), body.firstAt(), farm);
                    dispatch.dispatch(farm);
                    return id;
                });
    }

    private List<String> validate(UUID farm, Plan body) {
        require(
                body.cadenceDays() >= 0
                        && body.cadenceDays() <= 365
                        && body.deadlineMinutes() > 0
                        && body.deadlineMinutes() <= 10080,
                422,
                "INVALID_DEADLINE");
        require(
                body.firstAt() == null
                        || body.firstAt().isAfter(OffsetDateTime.now().minusMinutes(10)),
                422,
                "INVALID_TIME");
        require(
                body.checklist() != null
                        && !body.checklist().isEmpty()
                        && body.checklist().size() <= 30,
                422,
                "INVALID_CHECKLIST");
        var checks = body.checklist().stream().map(x -> field(x, 80)).distinct().toList();
        require(checks.size() == body.checklist().size(), 422, "INVALID_CHECKLIST");
        store.position(farm, body.batchId(), body.penId(), null);
        store.candidate(farm, body.memberId(), body.penId(), "WORKER");

        return checks;
    }

    record Revision(Plan plan, String reason) {}

    public UUID revise(UUID farm, UUID id, Revision input) {
        var s = store.access.farm(farm, true);
        s.manage();
        long expected = store.access.version();
        var body = input.plan();
        require(body != null, 422, "DOMAIN_VALIDATION");
        var reason = field(input.reason(), 240);
        return store.access.command(
                s.user(),
                farm,
                List.of(expected, store.encode(body)),
                reason,
                () -> {
                    var old =
                            store.one(store.inspectionServiceMapper.lockPlan(farm, id));
                    require(
                            (long) old.get("row_version") == expected
                                    && !"FINISHED".equals(old.get("status")),
                            412,
                            "VERSION_MISMATCH");
                    require(
                            old.get("batch_id").equals(body.batchId())
                                    && old.get("pen_id").equals(body.penId()),
                            422,
                            "PLAN_TARGET_CHANGED");
                    // A due slot belongs to the original version even if the scheduler
                    // skipped this farm while another command held its row lock.
                    require(!Boolean.TRUE.equals(old.get("due")), 409, "PLAN_DISPATCH_PENDING");
                    var checks = validate(farm, body);
                    UUID series = (UUID) old.get("series_id");
                    if (series == null) series = id;
                    var slot =
                            store.inspectionServiceMapper.resolveSlot(body.firstAt(), id);
                    require(
                            store.inspectionServiceMapper.findIssuedSlots(farm, series, slot)
                                    .isEmpty(),
                            409,
                            "PLAN_SLOT_ISSUED");
                    store.inspectionServiceMapper.finishPlan(id);
                    UUID next =
                            store.inspectionServiceMapper.insertRevision(farm, field(body.name(), 60), body.batchId(), body.penId(), body.memberId(), store.encode(checks), (String) old.get("timezone"), body.cadenceDays(), body.deadlineMinutes(), slot, (String) old.get("status"), id, series, (int) old.get("revision") + 1, reason, s.user().id());
                    if ("ACTIVE".equals(old.get("status"))) dispatch.dispatch(farm);
                    return next;
                });
    }

    public UUID state(UUID farm, UUID id, String action, Action body) {
        var s = store.access.farm(farm, true);
        s.manage();
        return store.access.command(
                s.user(),
                farm,
                body,
                field(body.reason(), 240),
                () -> {
                    boolean pause = action.equals("pause");
                    store.one(store.inspectionServiceMapper.findPlan(farm, id));
                    require(
                            store.inspectionServiceMapper.updatePlanState(pause ? "PAUSED" : "ACTIVE", pause, id, farm, pause ? "ACTIVE" : "PAUSED", store.access.version())
                                    == 1,
                            412,
                            "VERSION_MISMATCH");
                    if (!pause) dispatch.dispatch(farm);
                    return id;
                });
    }

    public Object tasks(UUID farm) {
        var s = store.access.farm(farm, false);
        return store.inspectionServiceMapper.findTasks(farm, s.manager(), s.user().id());
    }

    public UUID change(UUID farm, UUID id, String action, Action body) {
        var s = store.access.farm(farm, true);
        boolean start = action.equals("start");
        if (!start) s.manage();
        var t = task(store, farm, id);
        UUID pen = (UUID) t.get("pen_id");
        if (start) {
            require(s.user().id().equals(t.get("assignee")), 404, "NOT_FOUND");
            store.area(s, pen, "WORKER");
        }
        return store.access.command(
                s.user(),
                farm,
                body,
                start ? null : field(body.reason(), 240),
                () -> {
                    require(
                            (long) t.get("row_version") == store.access.version(),
                            412,
                            "VERSION_MISMATCH");
                    String status = (String) t.get("status");
                    boolean moved = status.equals("MOVED"), reassign = action.equals("reassign");
                    require(
                            status.equals("PENDING")
                                    || (!start && moved)
                                    || (reassign
                                            && status.equals("STARTED")
                                            && t.get("assignee") == null),
                            409,
                            "TASK_STATE");
                    if (reassign) {
                        var pos = store.position(farm, (UUID) t.get("batch_id"), pen, null);
                        UUID next = store.candidate(farm, body.memberId(), pen, "WORKER");
                        require(!next.equals(t.get("assignee")), 409, "SAME_MEMBER");
                        store.inspectionServiceMapper.resetTaskLocation(((Number) pos.get("location_version")).longValue(), id);
                        store.inspectionServiceMapper.reassignWork(next, (UUID) t.get("work_id"));
                    } else {
                        store.inspectionServiceMapper.updateTaskState(start ? "STARTED" : "CANCELLED", id);
                        if (start)
                            store.inspectionServiceMapper.bumpWorkVersion((UUID) t.get("work_id"));
                        else
                            store.inspectionServiceMapper.cancelWork(body.reason(), (UUID) t.get("work_id"));
                    }
                    return id;
                });
    }

    static Map<String, Object> task(FieldStore store, UUID farm, UUID id) {
        return store.one(store.inspectionServiceMapper.lockTask(farm, id));
    }
}
