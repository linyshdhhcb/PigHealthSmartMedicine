package com.linyi.pighealth.clinical;

import static com.linyi.pighealth.system.ApiError.*;

import com.linyi.pighealth.system.Access;
import com.linyi.pighealth.system.ApiError;

import org.springframework.jdbc.core.JdbcTemplate;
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
    private final JdbcTemplate db;

    ExecutionService(Access access, JdbcTemplate db) {
        this.access = access;
        this.db = db;
    }

    private static final String SELECT =
            """
            with actor as (select ?::uuid uid,?::boolean manager), allowed as (
            select t.*,manager,
            exists(select from care_task_actor c where c.id=t.id and c.account_id=uid and c.role='WORKER') as worker,
            exists(select from care_task_actor c where c.id=t.id and c.account_id=uid and c.role='VET') as vet
            from care_task_scope t,actor where t.farm_id=?)
            select id,worker,vet,manager,case_no as "caseNo",revision,ordinal,status,plan_status as "planStatus",
            row_version as "rowVersion",pen_id as "penId",valid_position as "validPosition",batch,house,pen,
            due_at as "dueAt",current_status as "workStatus",login_norm as assignee,
            case when worker or vet then content end content,case when worker or vet then feedback_required end as "feedbackRequired"
            from allowed where (worker or vet or manager)
            """;

    public Object list(UUID farm) {
        var s = access.farm(farm, false);
        return db.queryForList(
                SELECT + " order by status='BLOCKED' desc,due_at,id",
                s.user().id(),
                s.manager(),
                farm);
    }

    private Map<String, Object> get(Access.Scope s, UUID id) {
        return db
                .queryForList(SELECT + " and id=?", s.user().id(), s.manager(), s.farmId(), id)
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
                db.queryForList(
"""
                        select r.id,r.action,a.login_norm as author,r.occurred_at as "occurredAt",case when v.id is null then r.verification_status else 'VERIFIED' end as "verificationStatus",
case when ? then v.note end as verification,
                        case when ? or action in ('ASSIGN','BLOCK') then result end result,
                        case when ? then completed_items end as "completedItems",case when ? then actual_target end as "actualTarget"
                        from execution_record r left join execution_verification v on v.record_id=r.id join account a on a.id=r.actor_id where r.task_id=? order by r.created_at desc
""",
                        clinical,
                        clinical,
                        clinical,
                        clinical,
                        id));
        if (clinical)
            row.put(
                    "files",
                    db.queryForList(
                            """
                            select f.id,f.execution_record_id as "recordId" from health_file f join execution_record r on r.id=f.execution_record_id
                            where r.task_id=? order by f.created_at
                            """,
                            id));
        if (s.manager())
            row.put(
                    "people",
                    db.queryForList(
                            "select member_id as \"memberId\",login_norm login from duty_candidate"
                                    + " where farm_id=? and pen_id=? and role='WORKER'",
                            farm,
                            row.get("penId")));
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
                            db.queryForMap(
                                    "select t.* from care_task_scope t join work_item w on"
                                            + " t.work_id=w.id where t.id=? for update of w",
                                    id);
                    long version = access.version();
                    if (!late)
                        require((long) t.get("row_version") == version, 412, "VERSION_MISMATCH");
                    if (action.equals("verify")) {
                        require(
                                db.update(
                                                """
                                                insert into execution_verification(farm_id,record_id,verified_by,note)
                                                select farm_id,id,?,? from execution_record where task_id=? and id=? and action='LATE'
                                                on conflict do nothing
                                                """,
                                                actor,
                                                field(body.reason(), 240),
                                                id,
                                                body.recordId())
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
                            db.queryForObject(
                                    """
                                    insert into execution_record(farm_id,task_id,actor_id,action,occurred_at,result,completed_items,actual_target,verification_status)
                                    values(?,?,?,?,?,?,?,?,?) returning id
                                    """,
                                    UUID.class,
                                    farm,
                                    id,
                                    actor,
                                    event,
                                    occurred,
                                    feedback
                                            ? field(body.result(), 1000)
                                            : event.equals("START")
                                                    ? null
                                                    : field(body.reason(), 240),
                                    feedback || event.equals("BLOCK")
                                            ? field(body.completedItems(), 1000)
                                            : null,
                                    feedback || event.equals("BLOCK")
                                            ? field(body.actualTarget(), 240)
                                            : null,
                                    late ? "PENDING" : "RECORDED");
                    if (body.attachmentIds() != null) {
                        require(
                                body.attachmentIds().isEmpty()
                                        || (feedback || event.equals("BLOCK"))
                                                && body.attachmentIds().size() <= 6,
                                422,
                                "TOO_MANY_FILES");
                        for (UUID file : body.attachmentIds())
                            require(
                                    db.update(
                                                    """
                                                    update health_file set execution_record_id=? where farm_id=? and id=? and owner_id=? and incident_id is null and execution_record_id is null
                                                    """,
                                                    record,
                                                    farm,
                                                    file,
                                                    actor)
                                            == 1,
                                    404,
                                    "NOT_FOUND");
                    }
                    if (!late) advance(t, event, body.memberId());
                    if (!assign && !event.equals("START")) {
                        db.queryForList(
                                "select deliver_work(w,?) from work_item w where kind='CASE' and"
                                        + " source_id=?",
                                "CARE_" + event + "_" + record,
                                t.get("case_id"));
                        if (event.equals("BLOCK"))
                            db.update(
                                    """
                                    insert into notification(work_id,recipient,event,round_no)
                                    select w.id,m.account_id,?,w.round_no from work_item w join farm_supervisor m on m.farm_id=w.farm_id where w.id=? on conflict do nothing
                                    """,
                                    "CARE_BLOCK_" + record,
                                    t.get("work_id"));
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
        db.update("update execution_task set status=? where id=?", next, t.get("id"));
        if (event.equals("ASSIGN")) {
            require(
                    db.update(
                                    """
                                    update work_item w set assignee=c.account_id,queue=null,round_no=round_no+1,row_version=row_version+1 from duty_candidate c
                                    where w.id=? and c.member_id=? and c.farm_id=w.farm_id and c.pen_id=w.pen_id and c.role='WORKER'
                                    """,
                                    t.get("work_id"),
                                    member)
                            == 1,
                    422,
                    "INVALID_ASSIGNEE");
        } else if (next.equals("CANCELLED") || next.equals("DONE")) {
            db.update(
                    "update work_item set status=?,closed_at=now(),row_version=row_version+1 where"
                            + " id=?",
                    next,
                    t.get("work_id"));
            db.update(
                    "update care_plan set status='FINISHED',row_version=row_version+1 where id=?"
                            + " and status in ('ACTIVE','PAUSED') and not exists(select from"
                            + " execution_task where plan_id=care_plan.id and status not in"
                            + " ('DONE','CANCELLED'))",
                    t.get("plan_id"));
        } else
            db.update(
                    "update work_item set row_version=row_version+1 where id=?", t.get("work_id"));
        db.update(
                "update clinical_case set row_version=row_version+1,updated_at=clock_timestamp()"
                        + " where id=?",
                t.get("case_id"));
    }
}
