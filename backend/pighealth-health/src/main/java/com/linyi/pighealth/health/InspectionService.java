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
        return store.db.queryForList(
                """
                select p.id,p.name,p.status,p.next_at as "nextAt",p.cadence_days as "cadenceDays",
                  p.deadline_minutes as "deadlineMinutes",p.row_version as "rowVersion",p.checklist::text as checklist,
                  a.login_norm as login,b.code as batch,h.name as house,n.name as pen
                from inspection_plan p join membership m on p.member_id=m.id join account a on a.id=m.account_id
                join herd_batch b on b.id=p.batch_id join pen n on n.id=p.pen_id join house h on h.id=n.house_id
                where p.farm_id=? order by p.next_at,p.name
                """,
                farm);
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
                    require(
                            body.cadenceDays() >= 0
                                    && body.cadenceDays() <= 365
                                    && body.deadlineMinutes() > 0
                                    && body.deadlineMinutes() <= 10080,
                            422,
                            "INVALID_DEADLINE");
                    require(
                            body.firstAt() == null
                                    || body.firstAt()
                                            .isAfter(OffsetDateTime.now().minusMinutes(10)),
                            422,
                            "INVALID_TIME");
                    require(
                            body.checklist() != null
                                    && !body.checklist().isEmpty()
                                    && body.checklist().size() <= 30,
                            422,
                            "INVALID_CHECKLIST");
                    var checks =
                            body.checklist().stream().map(x -> field(x, 80)).distinct().toList();
                    require(checks.size() == body.checklist().size(), 422, "INVALID_CHECKLIST");
                    store.position(farm, body.batchId(), body.penId(), null);
                    store.candidate(farm, body.memberId(), body.penId(), "WORKER");
                    UUID id =
                            store.db.queryForObject(
                                    """
                                    insert into inspection_plan(farm_id,name,batch_id,pen_id,member_id,checklist,timezone,cadence_days,deadline_minutes,next_at)
                                    select id,?,?,?,?,?::jsonb,timezone,?,?,coalesce(?,now()) from farm where id=? returning id
                                    """,
                                    UUID.class,
                                    field(body.name(), 60),
                                    body.batchId(),
                                    body.penId(),
                                    body.memberId(),
                                    store.encode(checks),
                                    body.cadenceDays(),
                                    body.deadlineMinutes(),
                                    body.firstAt(),
                                    farm);
                    dispatch.dispatch(farm);
                    return id;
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
                    store.one("select id from inspection_plan where farm_id=? and id=?", farm, id);
                    require(
                            store.db.update(
                                            """
                                            update inspection_plan set status=?,row_version=row_version+1,
                                               next_at=case when ? then next_at else greatest(next_at,now()) end
                                            where id=? and farm_id=? and status=? and row_version=?
                                            """,
                                            pause ? "PAUSED" : "ACTIVE",
                                            pause,
                                            id,
                                            farm,
                                            pause ? "ACTIVE" : "PAUSED",
                                            store.access.version())
                                    == 1,
                            412,
                            "VERSION_MISMATCH");
                    if (!pause) dispatch.dispatch(farm);
                    return id;
                });
    }

    public Object tasks(UUID farm) {
        var s = store.access.farm(farm, false);
        return store.db.queryForList(
                """
                select t.id,t.status,t.slot_start as "slotStart",w.due_at as "dueAt",w.row_version as "rowVersion",
                  w.current_status as "workStatus",a.login_norm as login,p.name,p.checklist::text as checklist,
                  p.batch_id as "batchId",p.pen_id as "penId",n.house_id as "houseId",h.name as house,n.name as pen,
                  b.code as batch,z.head_count as stock
                from inspection_task t join inspection_plan p on p.id=t.plan_id
                join work_state w on w.kind='INSPECTION' and w.source_id=t.id and t.farm_id=w.farm_id
                left join account a on a.id=w.assignee join pen n on n.id=p.pen_id join house h on h.id=n.house_id
                join herd_batch b on b.id=p.batch_id join batch_balance z on z.batch_id=b.id and z.pen_id=n.id
                where t.farm_id=? and (? or (w.assignee=? and exists(select from duty_candidate c
                    where c.account_id=w.assignee and c.pen_id=w.pen_id and c.role='WORKER')))
                order by w.status='OPEN' desc,w.due_at,t.id
                """,
                farm,
                s.manager(),
                s.user().id());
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
                        store.db.update(
                                "update inspection_task set status='PENDING',location_version=?"
                                        + " where id=?",
                                pos.get("location_version"),
                                id);
                        store.db.update(
                                """
                                update work_item set assignee=?,queue=null,round_no=round_no+1,row_version=row_version+1 where id=?
                                """,
                                next,
                                t.get("work_id"));
                    } else {
                        store.db.update(
                                "update inspection_task set status=? where id=?",
                                start ? "STARTED" : "CANCELLED",
                                id);
                        if (start)
                            store.db.update(
                                    "update work_item set row_version=row_version+1 where id=?",
                                    t.get("work_id"));
                        else
                            store.db.update(
                                    """
                                    update work_item set status='CANCELLED',closed_at=now(),resolution=?,row_version=row_version+1 where id=?
                                    """,
                                    body.reason(),
                                    t.get("work_id"));
                    }
                    return id;
                });
    }

    static Map<String, Object> task(FieldStore store, UUID farm, UUID id) {
        return store.one(
                """
                select t.status,t.slot_start,t.location_version,p.batch_id,p.pen_id,p.checklist::text as checklist,
                  w.id as work_id,w.assignee,w.row_version
                from inspection_task t join inspection_plan p on p.id=t.plan_id
                join work_item w on w.kind='INSPECTION' and w.source_id=t.id and w.farm_id=t.farm_id
                where t.farm_id=? and t.id=? for update of t,w
                """,
                farm,
                id);
    }
}
