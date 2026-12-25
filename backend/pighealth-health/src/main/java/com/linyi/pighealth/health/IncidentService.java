package com.linyi.pighealth.health;

import static com.linyi.pighealth.system.ApiError.*;

import com.linyi.pighealth.system.Access.Scope;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.*;

@Service
@Transactional
public class IncidentService {
    record Report(
            UUID clientEventId,
            UUID batchId,
            UUID penId,
            UUID houseId,
            OffsetDateTime occurredAt,
            boolean countUnknown,
            Integer affectedCount,
            String discrepancy,
            String priority,
            String description,
            List<UUID> attachmentIds,
            boolean attachmentPending) {}

    record Change(
            UUID memberId,
            String reason,
            String description,
            List<UUID> attachmentIds,
            boolean attachmentPending) {}

    record Shift(UUID memberId, OffsetDateTime startsAt, OffsetDateTime endsAt) {}

    private final FieldStore store;
    private final EvidenceStore files;
    private final int urgentMinutes;
    private final int normalMinutes;

    IncidentService(
            FieldStore store,
            EvidenceStore files,
            @org.springframework.beans.factory.annotation.Value(
                            "${pighealth.incident.urgent-minutes:15}")
                    int urgent,
            @org.springframework.beans.factory.annotation.Value(
                            "${pighealth.incident.normal-minutes:120}")
                    int normal) {
        this.store = store;
        this.files = files;
        urgentMinutes = Math.max(1, urgent);
        normalMinutes = Math.max(1, normal);
    }

    // Use one authorization projection for collection, object, supplemental material and file
    // reads.
    private static final String SELECT =
"""
            with actor as (select ?::uuid uid), permitted as (
              select i.*,w.id as work_id,w.due_at,w.row_version,w.assignee,w.queue,w.current_status,
                i.reporter=uid as mine,
exists(select from triage_actor t where t.id=i.id and t.account_id=uid) as clinician,
exists(select from work_state r where r.kind='INFO' and r.source_id=i.id and r.assignee=uid and r.current_status='OPEN') as responder,
                exists(select from duty_candidate c where c.farm_id=i.farm_id and c.account_id=? and c.pen_id=i.pen_id
                  and (i.reporter=c.account_id or (c.role='VET' and (w.assignee=c.account_id or
                    (w.queue='VET' and exists(select from on_call v where v.pen_id=i.pen_id and v.account_id=c.account_id)))))) as has_area
              from actor,incident i join work_state w on w.farm_id=i.farm_id and w.source_id=i.id and w.kind='INCIDENT'
              where i.farm_id=?
            )
            select x.id,x.record_id as "recordId",x.work_id as "workId",x.row_version as "rowVersion",
              x.occurred_at as "occurredAt",x.received_at as "receivedAt",x.due_at as "dueAt",x.priority,
              x.affected_count as "affectedCount",x.count_unknown as "countUnknown",x.attachment_pending as "attachmentPending",
              x.pen_id as "penId",x.snapshot->>'house_name' as house,x.snapshot->>'pen_name' as pen,
              x.snapshot->>'batch_code' as batch,x.snapshot->>'head_count' as stock,
              case when ? then x.snapshot->>'stock_event_id' end as "stockEventId",
              x.mine,x.clinician as "canTriage",x.responder as "canRespond",
x.first_accepted_at as "firstAcceptedAt",x.closed_at as "closedAt",
(select progress from triage_source where id=x.duplicate_of_id) as "originalStatus",
(select k.case_no from case_incident l join clinical_case k on k.id=l.case_id where l.incident_id=x.id and l.ended_at is null) as "caseNo",
(select p.phase from case_incident l join case_phase p on p.id=l.case_id where l.incident_id=x.id and l.ended_at is null) as "caseProgress",
(select p.public_summary from case_incident l join case_phase p on p.id=l.case_id where l.incident_id=x.id and l.ended_at is null) as "caseSummary",
exists(select from case_incident l join clinical_case k on k.id=l.case_id join case_note n on n.round_id=k.current_round_id where l.incident_id=x.id and l.ended_at is null and n.kind='CONFIRMATION') as "confirmed",
case when x.mine or x.clinician then x.feedback end feedback,
x.mine or x.has_area or x.responder as "canRead",a.login_norm as reporter,b.login_norm as vet,
              case when x.current_status='UNASSIGNED' then 'UNASSIGNED' else x.status end status,
              case when x.mine or x.has_area or x.responder then x.description end description,
              case when x.mine or x.has_area or x.responder then x.discrepancy end discrepancy
            from permitted x join account a on a.id=x.reporter left join account b on b.id=x.assignee
            where (? or x.has_area or x.responder)
""";

    static Map<String, Object> visible(FieldStore store, Scope s, UUID id, boolean privateData) {
        var row =
                store.one(
                        SELECT + " and x.id=?",
                        s.user().id(),
                        s.user().id(),
                        s.farmId(),
                        s.manager(),
                        s.manager(),
                        id);
        require(!privateData || (boolean) row.get("canRead"), 404, "NOT_FOUND");
        return row;
    }

    public Object list(UUID farm) {
        var s = store.access.farm(farm, false);
        return store.db.queryForList(
                SELECT + " order by x.priority='HIGH' desc,x.received_at desc,x.id",
                s.user().id(),
                s.user().id(),
                farm,
                s.manager(),
                s.manager());
    }

    public Map<String, Object> detail(UUID farm, UUID id) {
        var s = store.access.farm(farm, false);
        var row = visible(store, s, id, false);
        if ((boolean) row.get("canRead")) {
            row.put(
                    "events",
                    store.db.queryForList(
"""
select action,happened_at as "happenedAt",case when ? or action='REQUEST_INFO'
 or (? and action='REQUEST_REVIEW') then note end note,case when ? or ? then feedback end feedback from incident_event
where farm_id=? and incident_id=? order by id desc
""",
                            row.get("canTriage"),
                            row.get("mine"),
                            row.get("mine"),
                            row.get("canTriage"),
                            farm,
                            id));
            row.put(
                    "supplements",
                    store.db.queryForList(
                            """
                            select b.id,b.description,a.login_norm as author,b.created_at as "createdAt"
                            from incident_supplement b join account a on b.author=a.id where b.farm_id=? and b.incident_id=?
                            order by b.created_at
                            """,
                            farm,
                            id));
            row.put(
                    "files",
                    store.db.queryForList(
                            """
                            select id,supplement_id as "supplementId",size_bytes as "sizeBytes",media_type as "mediaType"
                            from health_file where farm_id=? and incident_id=? order by created_at
                            """,
                            farm,
                            id));
        }
        return row;
    }

    public Map<String, Object> report(UUID farm, Report body) {
        var s = store.access.farm(farm, true);
        store.area(s, body.penId(), null);
        UUID id =
                store.submit(
                        s, "INCIDENT", body.clientEventId(), body, () -> register(s, null, body));
        var result = visible(store, s, id, false);
        result.put("submissionKind", "INCIDENT");
        if (body.clientEventId() != null) result.put("clientEventId", body.clientEventId());
        return result;
    }

    UUID register(Scope s, UUID record, Report body) {
        require(body.occurredAt() != null, 422, "INVALID_TIME");
        var pos = store.position(s.farmId(), body.batchId(), body.penId(), body.occurredAt());
        require(pos.get("house_id").equals(body.houseId()), 404, "NOT_FOUND");
        require(
                body.countUnknown()
                        ? body.affectedCount() == null
                        : body.affectedCount() != null && body.affectedCount() > 0,
                422,
                "INVALID_COUNT");
        if (!body.countUnknown() && body.affectedCount() > (int) pos.get("head_count"))
            require(
                    body.discrepancy() != null && !body.discrepancy().isBlank(),
                    422,
                    "COUNT_EXPLANATION");
        boolean urgent = "HIGH".equals(body.priority());
        require(urgent || "NORMAL".equals(body.priority()), 422, "INVALID_PRIORITY");
        UUID id =
                store.db.queryForObject(
                        """
                        insert into incident(farm_id,record_id,reporter,batch_id,pen_id,house_id,snapshot,occurred_at,
                            affected_count,count_unknown,discrepancy,priority,description,attachment_pending)
                        values(?,?,?,?,?,?,?::jsonb,?,?,?,?,?,?,?) returning id
                        """,
                        UUID.class,
                        s.farmId(),
                        record,
                        s.user().id(),
                        body.batchId(),
                        body.penId(),
                        body.houseId(),
                        store.encode(pos),
                        body.occurredAt(),
                        body.affectedCount(),
                        body.countUnknown(),
                        body.discrepancy(),
                        body.priority(),
                        field(body.description(), 2000),
                        body.attachmentPending());
        files.bind(s, id, null, body.attachmentIds());
        store.db.update(
                """
                insert into work_item(farm_id,space,kind,source_id,title,queue,role,pen_id,priority,due_at)
                values(?,'FARM','INCIDENT',?,?,
                    case when exists(select from on_call where farm_id=? and pen_id=?) then 'VET' else 'MANAGER' end,
                    'VET',?,?,now()+make_interval(mins=>?))
                """,
                s.farmId(),
                id,
                "异常上报 · " + pos.get("batch_code"),
                s.farmId(),
                body.penId(),
                body.penId(),
                urgent ? "URGENT" : "NORMAL",
                urgent ? urgentMinutes : normalMinutes);
        if (record != null) store.access.audit(s.user(), s.farmId(), "REPORT_INCIDENT", id, null);
        return id;
    }

    public UUID change(UUID farm, UUID id, String action, Change body) {
        var s = store.access.farm(farm, true);
        boolean assign = action.equals("assign");
        if (assign) s.manage();
        var row = visible(store, s, id, !assign);
        require(
                assign
                        || (boolean) row.get("canRespond")
                        || (boolean) row.get("mine")
                        || s.user().login().equals(row.get("vet")),
                403,
                "ACTION_FORBIDDEN");
        return store.access.command(
                s.user(),
                farm,
                store.encode(body),
                assign ? field(body.reason(), 240) : null,
                () -> {
                    long version = store.access.version();
                    UUID work = (UUID) row.get("workId");
                    if (assign)
                        require(
                                Set.of("WAITING", "UNASSIGNED").contains(row.get("status")),
                                409,
                                "INVALID_TRANSITION");
                    else if ("NEEDS_INFO".equals(row.get("status")))
                        require((boolean) row.get("canRespond"), 403, "ACTION_FORBIDDEN");
                    if (assign) {
                        UUID who =
                                store.candidate(
                                        farm, body.memberId(), (UUID) row.get("penId"), "VET");
                        require(
                                store.db.update(
                                                """
                                                update work_item set assignee=?,queue=null,round_no=round_no+1,row_version=row_version+1
                                                where id=? and row_version=? and status='OPEN'
                                                """,
                                                who,
                                                work,
                                                version)
                                        == 1,
                                412,
                                "VERSION_MISMATCH");
                    } else {
                        require(
                                store.db.update(
                                                "update work_item set row_version=row_version+1"
                                                        + " where id=? and row_version=? and"
                                                        + " status='OPEN'",
                                                work,
                                                version)
                                        == 1,
                                412,
                                "VERSION_MISMATCH");
                        UUID supplement =
                                store.db.queryForObject(
                                        """
                                        insert into incident_supplement(farm_id,incident_id,author,description) values(?,?,?,?) returning id
                                        """,
                                        UUID.class,
                                        farm,
                                        id,
                                        s.user().id(),
                                        field(body.description(), 2000));
                        files.bind(s, id, supplement, body.attachmentIds());
                        if ((boolean) row.get("mine"))
                            store.db.update(
                                    "update incident set attachment_pending=? where id=?",
                                    body.attachmentPending(),
                                    id);
                        store.db.queryForList(
                                "select deliver_work(w,?) from work_item w where id=?",
                                "SUPPLEMENT_" + version,
                                work);
                    }
                    return id;
                });
    }

    public Object shifts(UUID farm) {
        store.access.farm(farm, false).manage();
        return store.db.queryForList(
                """
                select s.id,s.status,s.row_version as "rowVersion",s.starts_at as "startsAt",s.ends_at as "endsAt",a.login_norm as login
                from vet_shift s join membership m on m.id=s.member_id join account a on a.id=m.account_id
                where s.farm_id=? order by s.starts_at desc
                """,
                farm);
    }

    public UUID schedule(UUID farm, Shift input) {
        var s = store.access.farm(farm, true);
        s.manage();
        return store.access.command(
                s.user(),
                farm,
                input,
                null,
                () -> {
                    require(
                            input.startsAt() != null
                                    && input.endsAt() != null
                                    && input.endsAt().isAfter(input.startsAt())
                                    && input.endsAt().isAfter(OffsetDateTime.now()),
                            422,
                            "INVALID_TIME");
                    store.one(
                            "select member_id from duty_candidate where farm_id=? and member_id=?"
                                    + " and role='VET'",
                            farm,
                            input.memberId());
                    return store.db.queryForObject(
                            "insert into vet_shift(farm_id,member_id,starts_at,ends_at)"
                                    + " values(?,?,?,?) returning id",
                            UUID.class,
                            farm,
                            input.memberId(),
                            input.startsAt(),
                            input.endsAt());
                });
    }

    public UUID cancel(UUID farm, UUID id, String reason) {
        var s = store.access.farm(farm, true);
        s.manage();
        return store.access.command(
                s.user(),
                farm,
                id,
                field(reason, 240),
                () -> {
                    require(
                            store.db.update(
                                            """
                                            update vet_shift set status='CANCELLED',row_version=row_version+1
                                            where farm_id=? and id=? and row_version=? and status='ACTIVE'
                                            """,
                                            farm,
                                            id,
                                            store.access.version())
                                    == 1,
                            412,
                            "VERSION_MISMATCH");
                    return id;
                });
    }
}
