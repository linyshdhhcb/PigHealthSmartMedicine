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
        return store.db.queryForList(
                """
                select r.id,r.task_id as "taskId",r.observed_at as "observedAt",r.observed_count as "observedCount",
                 r.outcome,r.notes,r.row_version as "rowVersion",r.answers::text as answers,p.checklist::text as checklist,
                 r.snapshot->>'house_name' as house,r.snapshot->>'pen_name' as pen,r.snapshot->>'batch_code' as batch,
                 (r.snapshot->>'head_count')::int as stock,
                 case when ? then r.snapshot->>'stock_event_id' end as "stockEventId",
                 a.login_norm as login,p.name,p.revision as "planRevision",
                 (select jsonb_agg(jsonb_build_object('id',i.id,'priority',i.priority,'status',(select progress from triage_source where id=i.id)) order by i.id)::text
                     from incident i where i.record_id=r.id) as incidents,
                 (select jsonb_agg(jsonb_build_object('at',c.created_at,'reason',c.reason,'changes',c.changes)
                   order by c.created_at)::text from inspection_correction c where c.record_id=r.id) as corrections
                from inspection_record r join inspection_task t on t.id=r.task_id join inspection_plan p on p.id=t.plan_id
                join account a on a.id=r.author where r.farm_id=? and (? or (r.author=? and exists(select from duty_candidate
                  where account_id=r.author and pen_id=p.pen_id and role='WORKER'))) order by r.observed_at desc
                """,
                s.manager(),
                farm,
                s.manager(),
                s.user().id());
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
                                    store.db.queryForObject(
                                            "select jsonb_array_length(?::jsonb)",
                                            Integer.class,
                                            t.get("checklist"));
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
                                    store.db.queryForObject(
                                            """
                                            insert into inspection_record(farm_id,task_id,author,observed_at,observed_count,outcome,answers,notes,snapshot)
                                            values(?,?,?,?,?,?,?::jsonb,?,?::jsonb) returning id
                                            """,
                                            UUID.class,
                                            farm,
                                            task,
                                            s.user().id(),
                                            body.observedAt(),
                                            body.observedCount(),
                                            body.outcome(),
                                            store.encode(body.answers()),
                                            body.notes(),
                                            store.encode(pos));
                            for (var report : reports) {
                                require(
                                        report != null
                                                && batch.equals(report.batchId())
                                                && pen.equals(report.penId()),
                                        422,
                                        "INVALID_TARGET");
                                incidents.register(s, record, report);
                            }
                            store.db.update(
                                    "update inspection_task set status='DONE' where id=?", task);
                            store.db.update(
                                    "update work_item set"
                                        + " status='DONE',closed_at=now(),row_version=row_version+1"
                                        + " where id=?",
                                    t.get("work_id"));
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
                store.db.queryForList(
                        "select id from incident where farm_id=? and record_id=? order by id",
                        UUID.class,
                        farm,
                        id));
        return receipt;
    }

    public UUID correct(UUID farm, UUID id, Correction body) {
        var s = store.access.farm(farm, true);
        var row =
                store.one(
                        """
                        select p.pen_id from inspection_record r join inspection_task t on r.task_id=t.id
                        join inspection_plan p on p.id=t.plan_id where r.farm_id=? and r.id=? and r.author=?
                        """,
                        farm,
                        id,
                        s.user().id());
        store.area(s, (UUID) row.get("pen_id"), "WORKER");
        return store.access.command(
                s.user(),
                farm,
                store.encode(body),
                field(body.reason(), 240),
                () -> {
                    require(
                            store.db.update(
                                            "update inspection_record set row_version=row_version+1"
                                                    + " where id=? and row_version=?",
                                            id,
                                            store.access.version())
                                    == 1,
                            412,
                            "VERSION_MISMATCH");
                    return store.db.queryForObject(
                            """
                            insert into inspection_correction(farm_id,record_id,author,reason,changes) values(?,?,?,?,?) returning id
                            """,
                            UUID.class,
                            farm,
                            id,
                            s.user().id(),
                            body.reason(),
                            field(body.changes(), 1000));
                });
    }

    public Object result(UUID farm, UUID id) {
        var s = store.access.farm(farm, false);
        var receipt =
                store.one(
                        """
                        select h.subject,r.task_id,coalesce(p.pen_id,i.pen_id) pen_id
                        from health_submission h
                        left join inspection_record r on r.id=h.subject and r.farm_id=h.farm_id and r.author=h.actor
                        left join inspection_task t on t.id=r.task_id and t.farm_id=h.farm_id
                        left join inspection_plan p on p.id=t.plan_id and p.farm_id=h.farm_id
                        left join incident i on i.id=h.subject and i.farm_id=h.farm_id and i.reporter=h.actor and i.record_id is null
                        where h.farm_id=? and h.actor=? and h.client_event_id=?
                        """,
                        farm,
                        s.user().id(),
                        id);
        UUID subject = (UUID) receipt.get("subject"),
                task = (UUID) receipt.get("task_id"),
                pen = (UUID) receipt.get("pen_id");
        // Only a genuinely missing receipt permits the offline client to replay a write.
        require(pen != null, 409, "INVALID_RECEIPT");
        if (!s.manager())
            require(
                    Boolean.TRUE.equals(
                            store.db.queryForObject(
                                    """
                                    select exists(select from duty_candidate where farm_id=? and account_id=? and pen_id=? and (? or role='WORKER'))
                                    """,
                                    Boolean.class,
                                    farm,
                                    s.user().id(),
                                    pen,
                                    task == null)),
                    403,
                    "ACTION_FORBIDDEN");
        return task == null
                ? Map.of("id", subject, "clientEventId", id, "submissionKind", "INCIDENT")
                : inspectionReceipt(farm, task, id, subject);
    }
}
