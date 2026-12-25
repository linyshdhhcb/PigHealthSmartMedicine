package com.linyi.pighealth.health;

import static com.linyi.pighealth.system.ApiError.*;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.OffsetDateTime;
import java.util.*;

@Service
@Transactional
public class RecordService {
    record Submission(
            UUID clientEventId,
            OffsetDateTime observedAt,
            int observedCount,
            String outcome,
            List<String> answers,
            String notes,
            List<IncidentService.Report> incidents) {}

    record Correction(String reason, String changes) {}

    private final FieldStore store;
    private final IncidentService incidents;

    RecordService(FieldStore store, IncidentService incidents) {
        this.store = store;
        this.incidents = incidents;
    }

    public Object records(UUID farm) {
        var s = store.access.farm(farm, false);
        return store.recordServiceMapper.findRecords(s.manager(), farm, s.user().id());
    }

    public Object submit(UUID farm, UUID task, Submission body) {
        var s = store.access.farm(farm, true);
        var t = InspectionService.task(store, farm, task);
        require(s.user().id().equals(t.get("assignee")), 404, "NOT_FOUND");
        UUID pen = (UUID) t.get("pen_id"), batch = (UUID) t.get("batch_id");
        store.area(s, pen, "WORKER");
        UUID id =
                store.submit(
                        s,
                        "INSPECTION:" + task,
                        body.clientEventId(),
                        body,
                        () -> {
                            require(
                                    store.access.version() == (long) t.get("row_version"),
                                    412,
                                    "VERSION_MISMATCH");
                            require("STARTED".equals(t.get("status")), 409, "TASK_STATE");
                            require(
                                    body.observedAt() != null
                                            && !body.observedAt()
                                                    .toInstant()
                                                    .isBefore(
                                                            ((Timestamp) t.get("slot_start"))
                                                                    .toInstant()
                                                                    .truncatedTo(
                                                                            java.time.temporal
                                                                                    .ChronoUnit
                                                                                    .SECONDS)),
                                    422,
                                    "INVALID_TIME");
                            var pos = store.position(farm, batch, pen, body.observedAt());
                            require(
                                    pos.get("location_version").equals(t.get("location_version")),
                                    409,
                                    "LOCATION_CHANGED");
                            require(
                                    body.observedCount() > 0
                                            && body.observedCount() <= (int) pos.get("head_count"),
                                    422,
                                    "INVALID_COUNT");
                            int size =
                                    store.recordServiceMapper.checklistLength((String) t.get("checklist"));
                            require(
                                    body.answers() != null && body.answers().size() == size,
                                    422,
                                    "INVALID_CHECKLIST");
                            for (String a : body.answers())
                                require(
                                        "NORMAL".equals(a) || "ABNORMAL".equals(a),
                                        422,
                                        "INVALID_CHECKLIST");
                            var reports =
                                    body.incidents() == null
                                            ? List.<IncidentService.Report>of()
                                            : body.incidents();
                            boolean abnormal = body.answers().contains("ABNORMAL");
                            require(
                                    (abnormal ? "ABNORMAL" : "NORMAL").equals(body.outcome())
                                            && abnormal == !reports.isEmpty()
                                            && reports.size() <= 10,
                                    422,
                                    "INCIDENT_REQUIRED");
                            UUID record =
                                    store.recordServiceMapper.insertRecord(farm, task, s.user().id(), body.observedAt(), body.observedCount(), body.outcome(), store.encode(body.answers()), body.notes(), store.encode(pos));
                            for (var report : reports) {
                                require(
                                        report != null
                                                && batch.equals(report.batchId())
                                                && pen.equals(report.penId()),
                                        422,
                                        "INVALID_TARGET");
                                incidents.register(s, record, report);
                            }
                            store.recordServiceMapper.completeTask(task);
                            store.recordServiceMapper.completeWork((UUID) t.get("work_id"));
                            return record;
                        });
        return inspectionReceipt(farm, task, body.clientEventId(), id);
    }

    private Map<String, Object> inspectionReceipt(UUID farm, UUID task, UUID event, UUID id) {
        var receipt = new LinkedHashMap<String, Object>();
        receipt.put("id", id);
        receipt.put("taskId", task);
        receipt.put("submissionKind", "INSPECTION");
        if (event != null) receipt.put("clientEventId", event);
        receipt.put(
                "incidentIds",
                store.recordServiceMapper.findIncidentIds(farm, id));
        return receipt;
    }

    public UUID correct(UUID farm, UUID id, Correction body) {
        var s = store.access.farm(farm, true);
        var row =
                store.one(store.recordServiceMapper.findOwnedRecord(farm, id, s.user().id()));
        store.area(s, (UUID) row.get("pen_id"), "WORKER");
        return store.access.command(
                s.user(),
                farm,
                store.encode(body),
                field(body.reason(), 240),
                () -> {
                    require(
                            store.recordServiceMapper.advanceRecordVersion(id, store.access.version())
                                    == 1,
                            412,
                            "VERSION_MISMATCH");
                    return store.recordServiceMapper.insertCorrection(farm, id, s.user().id(), body.reason(), field(body.changes(), 1000));
                });
    }

    public Object result(UUID farm, UUID id) {
        var s = store.access.farm(farm, false);
        var receipt =
                store.one(store.recordServiceMapper.findReceipt(farm, s.user().id(), id));
        UUID subject = (UUID) receipt.get("subject"),
                task = (UUID) receipt.get("task_id"),
                pen = (UUID) receipt.get("pen_id");
        // Only a genuinely missing receipt permits the offline client to replay a write.
        require(pen != null, 409, "INVALID_RECEIPT");
        if (!s.manager())
            require(
                    Boolean.TRUE.equals(
                            store.recordServiceMapper.canReadReceipt(farm, s.user().id(), pen, task == null)),
                    403,
                    "ACTION_FORBIDDEN");
        return task == null
                ? Map.of("id", subject, "clientEventId", id, "submissionKind", "INCIDENT")
                : inspectionReceipt(farm, task, id, subject);
    }
}
