package com.linyi.pighealth.clinical;

import static com.linyi.pighealth.system.ApiError.*;

import com.linyi.pighealth.system.Access;
import com.linyi.pighealth.system.ApiError;

import com.linyi.pighealth.clinical.mapper.ExecutionServiceMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.*;

@Service
@Transactional
public class ExecutionService {
    record Input(
            UUID memberId,
            UUID recordId,
            String reason,
            String result,
            String completedItems,
            String actualTarget,
            OffsetDateTime occurredAt,
            Boolean complete,
            List<UUID> attachmentIds) {}

    private final Access access;
    private final ExecutionServiceMapper mapper;

    ExecutionService(Access access, ExecutionServiceMapper mapper) {
        this.access = access;
        this.mapper = mapper;
    }

    public Object list(UUID farm) {
        var s = access.farm(farm, false);
        return mapper.findTasks(s.user().id(), s.manager(), farm);
    }

    private Map<String, Object> get(Access.Scope s, UUID id) {
        return mapper.findTask(s.user().id(), s.manager(), s.farmId(), id)
                .stream()
                .findFirst()
                .orElseThrow(() -> new ApiError(404, "NOT_FOUND"));
    }

    public Object detail(UUID farm, UUID id) {
        var s = access.farm(farm, false);
        var row = get(s, id);
        boolean clinical = (boolean) row.get("vet") || (boolean) row.get("worker");
        row.put(
                "records",
                mapper.findRecords(clinical, id));
        if (clinical)
            row.put(
                    "files",
                    mapper.findFiles(id));
        if (s.manager())
            row.put(
                    "people",
                    mapper.findWorkerCandidates(farm, (UUID) row.get("penId")));
        return row;
    }

    public UUID change(UUID farm, UUID id, String action, Input body) {
        var s = access.farm(farm, true);
        var actor = s.user().id();
        return access.command(
                s.user(),
                farm,
                body,
                null,
                () -> {
                    var row = get(s, id);
                    boolean assign = action.equals("assign"),
                            terminate = action.equals("terminate"),
                            late = action.equals("late-feedback");
                    if (assign) s.manage();
                    else
                        require(
                                (boolean)
                                        row.get(
                                                terminate || action.equals("verify")
                                                        ? "vet"
                                                        : "worker"),
                                403,
                                "ACTION_FORBIDDEN");
                    var t =
                            mapper.lockTask(id);
                    long version = access.version();
                    if (!late)
                        require((long) t.get("row_version") == version, 412, "VERSION_MISMATCH");
                    if (action.equals("verify")) {
                        require(
                                mapper.verifyRecord(actor, field(body.reason(), 240), id, body.recordId())
                                        == 1,
                                409,
                                "NOT_PENDING");
                        return body.recordId();
                    }
                    String status = (String) t.get("status");
                    boolean active =
                            "ACTIVE".equals(t.get("plan_status"))
                                    && (boolean) t.get("valid_position");
                    boolean finished = Set.of("DONE", "CANCELLED").contains(status);
                    if (late)
                        require(
                                !active || finished || version < (long) t.get("row_version"),
                                409,
                                "NOT_HISTORICAL");
                    else require(!finished && (active || terminate), 409, "INVALID_TRANSITION");
                    boolean done = Boolean.TRUE.equals(body.complete());
                    String event =
                            switch (action) {
                                case "assign" -> "ASSIGN";
                                case "start" -> {
                                    require(status.equals("PENDING"), 409, "INVALID_TRANSITION");
                                    yield "START";
                                }
                                case "block" -> {
                                    require(
                                            Set.of("PENDING", "STARTED").contains(status),
                                            409,
                                            "INVALID_TRANSITION");
                                    yield "BLOCK";
                                }
                                case "executions" -> {
                                    require(
                                            status.equals("STARTED") && body.complete() != null,
                                            409,
                                            "INVALID_TRANSITION");
                                    yield done ? "COMPLETE" : "PARTIAL";
                                }
                                case "terminate" -> "TERMINATE";
                                case "late-feedback" -> "LATE";
                                default -> throw new ApiError(400, "INVALID_REQUEST");
                            };
                    boolean feedback = late || event.equals("PARTIAL") || event.equals("COMPLETE");
                    OffsetDateTime occurred =
                            feedback || event.equals("BLOCK")
                                    ? body.occurredAt()
                                    : OffsetDateTime.now();
                    require(
                            occurred != null
                                    && !occurred.isAfter(OffsetDateTime.now())
                                    && !occurred.toInstant()
                                            .isBefore(
                                                    ((java.sql.Timestamp) t.get("signed_at"))
                                                            .toInstant()),
                            422,
                            "INVALID_TIME");
                    UUID record =
                            mapper.insertExecutionRecord(farm, id, actor, event, occurred, feedback ? field(body.result(), 1000) : event.equals("START") ? null : field(body.reason(), 240), feedback || event.equals("BLOCK") ? field(body.completedItems(), 1000) : null, feedback || event.equals("BLOCK") ? field(body.actualTarget(), 240) : null, late ? "PENDING" : "RECORDED");
                    if (body.attachmentIds() != null) {
                        require(
                                body.attachmentIds().isEmpty()
                                        || (feedback || event.equals("BLOCK"))
                                                && body.attachmentIds().size() <= 6,
                                422,
                                "TOO_MANY_FILES");
                        for (UUID file : body.attachmentIds())
                            access.bindEvidence(s, file, null, null, record);
                    }
                    if (!late) advance(t, event, body.memberId());
                    if (!assign && !event.equals("START")) {
                        mapper.deliverCaseWork("CARE_" + event + "_" + record, (UUID) t.get("case_id"));
                        if (event.equals("BLOCK"))
                            mapper.notifySupervisor("CARE_BLOCK_" + record, (UUID) t.get("work_id"));
                    }
                    return record;
                });
    }

    private void advance(Map<String, Object> t, String event, UUID member) {
        String next =
                switch (event) {
                    case "ASSIGN" -> "PENDING";
                    case "TERMINATE" -> "CANCELLED";
                    case "COMPLETE" -> "DONE";
                    case "BLOCK" -> "BLOCKED";
                    default -> "STARTED";
                };
        mapper.updateTaskStatus(next, (UUID) t.get("id"));
        if (event.equals("ASSIGN")) {
            require(
                    mapper.assignWork((UUID) t.get("work_id"), member)
                            == 1,
                    422,
                    "INVALID_ASSIGNEE");
        } else if (next.equals("CANCELLED") || next.equals("DONE")) {
            mapper.closeWork(next, (UUID) t.get("work_id"));
            mapper.finishPlan((UUID) t.get("plan_id"));
        } else
            mapper.bumpWorkVersion((UUID) t.get("work_id"));
        mapper.bumpCaseVersion((UUID) t.get("case_id"));
    }
}
