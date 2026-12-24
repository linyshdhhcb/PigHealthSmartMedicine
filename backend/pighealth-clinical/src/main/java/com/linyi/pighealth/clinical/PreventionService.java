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
    private final JdbcTemplate db;

    PreventionService(Access access, JdbcTemplate db) {
        this.access = access;
        this.db = db;
    }

    private Map<String, Object> one(String sql, Object... args) {
        return db.queryForList(sql, args).stream()
                .findFirst()
                .orElseThrow(() -> new ApiError(404, "NOT_FOUND"));
    }

    private boolean exists(String sql, Object... args) {
        return Boolean.TRUE.equals(
                db.queryForObject("select exists(" + sql + ")", Boolean.class, args));
    }

    public Object list(UUID farm, UUID id) {
        var scope = access.farm(farm, false);
        var actor = scope.user().id();
        var rows =
                db.queryForList(
                        """
                        with v as (select t.*,owner_vet_id=? and vet_ok as vet,? as manager,
                        coalesce(assignee_id=? and exists(select from duty_candidate c where c.pen_id=t.pen_id and c.role='WORKER' and c.account_id=t.assignee_id),false) worker
                        from prevention_state t where farm_id=? and (?::uuid is null or id=?))
                        select id,plan_id as "planId",plan_version as "planVersion",row_version as "rowVersion",revision,vet,manager,worker,
                        title,code,batch_id as "batchId",batch,pen_id as "penId",pen,house,assignee,status,
                        review_required as "reviewRequired",reason,review_note as "reviewNote",target_count as "targetCount",completed,
                        window_start as "windowStart",window_end as "windowEnd",medicated,
                        case when vet or worker then prescription_id end as "prescriptionId",
                        case when status in ('READY','ASSIGNED','DRAFT') then blocked end blocked,
                        case when not vet_ok then false else true end as "ownerActive"
                        from v where vet or (manager and status<>'DRAFT') or worker order by window_end,id
                        """,
                        actor,
                        scope.manager(),
                        actor,
                        farm,
                        id,
                        id);
        if (id == null) return rows;
        require(!rows.isEmpty(), 404, "NOT_FOUND");
        var row = rows.getFirst();
        row.put(
                "history",
                db.queryForList(
                        """
                        select r.revision,r.remaining,r.window_start as "windowStart",r.window_end as "windowEnd",r.reason as change,
                        n.name pen,q.assigned_at as "assignedAt",w.login_norm as assignee,e.completed,e.reason,e.occurred_at as "occurredAt",a.login_norm actor
                        from prevention_revision r join pen n on n.id=r.pen_id
                        left join prevention_assignment q on q.target_id=r.target_id and q.revision=r.revision left join account w on w.id=q.assignee_id
                        left join prevention_execution e on e.target_id=r.target_id and e.revision=r.revision
                        left join account a on a.id=e.actor where r.target_id=? and (? or e.actor=? or r.revision=?) order by r.revision
                        """,
                        id,
                        scope.manager() || Boolean.TRUE.equals(row.get("vet")),
                        actor,
                        row.get("revision")));
        if (Boolean.TRUE.equals(row.get("vet")))
            row.put(
                    "eligiblePenIds",
                    db.queryForList(
                            "select pen_id from prevention_positions(?,?)", UUID.class, id, actor));
        if (scope.manager())
            row.put(
                    "workers",
                    db.queryForList(
                            """
                            select c.member_id as "memberId",c.login_norm login from duty_candidate c join prevention_target t on t.pen_id=c.pen_id
                            where t.id=? and c.role='WORKER' and (t.prescription_id is null or exists(select from prescription p where p.id=t.prescription_id and p.worker_id=c.account_id)) order by login
                            """,
                            id));
        if (scope.manager()
                && Boolean.FALSE.equals(row.get("ownerActive"))
                && !Set.of("DRAFT", "CLOSED", "CANCELLED").contains(row.get("status"))) {
            row.put(
                    "successors",
                    db.queryForList(
                            """
                            select member_id as "memberId",login_norm login from prevention_successor
                            where plan_id=? and account_id<>? order by login_norm
                            """,
                            row.get("planId"),
                            actor));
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
                            one(
                                    "select * from prevention_plan where farm_id=? and id=? and"
                                            + " status='CONFIRMED' for update",
                                    farm,
                                    id);
                    require(
                            (long) plan.get("row_version") == access.version(),
                            412,
                            "VERSION_MISMATCH");
                    var targets =
                            db.queryForList(
                                    """
                                    select id,row_version from prevention_target where plan_id=? and status not in ('CLOSED','CANCELLED')
                                    order by id for update
                                    """,
                                    id);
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
                            db.queryForList(
                                    """
                                    select account_id from prevention_successor where farm_id=? and plan_id=? and member_id=? and account_id<>?
                                    """,
                                    UUID.class,
                                    farm,
                                    id,
                                    input.memberId(),
                                    manager);
                    require(candidates.size() == 1, 409, "PREVENTION_HANDOVER_UNAVAILABLE");
                    var next = candidates.getFirst();
                    db.update(
                            """
                            insert into prevention_handover(farm_id,plan_id,previous_vet,next_vet,manager,reason,plan_version)
                            values(?,?,?,?,?,?,?)
                            """,
                            farm,
                            id,
                            plan.get("owner_vet_id"),
                            next,
                            manager,
                            reason,
                            access.version());
                    db.update(
                            "update prevention_plan set owner_vet_id=?,row_version=row_version+1"
                                    + " where id=?",
                            next,
                            id);
                    db.update(
                            """
                            update prevention_target set status=case when status='REVIEW' then 'REVIEW' else 'HOLD' end,
                            reason=case when status in ('ASSIGNED','READY') then 'VET_HANDOVER' else reason end,
                            assignee_id=null,row_version=row_version+1
                            where plan_id=? and status not in ('CLOSED','CANCELLED')
                            """,
                            id);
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
                exists(
                        "select from duty_candidate where farm_id=? and pen_id=? and role='VET' and"
                                + " account_id=?",
                        farm,
                        t.penId(),
                        actor),
                403,
                "ACTION_FORBIDDEN");
        require(
                exists(
                        "select from health_position where farm_id=? and batch_id=? and pen_id=?"
                                + " and head_count>=? and location_version=?",
                        farm,
                        batch,
                        t.penId(),
                        t.count(),
                        t.locationVersion()),
                409,
                "POSITION_CHANGED");
        require(
                !exists(
                        """
                        select from prevention_state where farm_id=? and batch_id=? and pen_id=? and lower(title)=lower(?) and status not in ('CANCELLED','CLOSED')
                        and window_start<? and window_end>? and id is distinct from ?
                        """,
                        farm,
                        batch,
                        t.penId(),
                        title,
                        end,
                        start,
                        current),
                409,
                "PREVENTION_CONFLICT");
        if (medicated) {
            require(
                    exists(
                            """
                            select from rx_state where id=? and farm_id=? and batch_id=? and pen_id=? and author_id=? and location_version=?
                            and status='ACTIVE' and blocked is null and valid_until>=?
                            """,
                            t.prescriptionId(),
                            farm,
                            batch,
                            t.penId(),
                            actor,
                            t.locationVersion(),
                            end),
                    409,
                    "RX_INVALID");
            require(
                    !exists(
                            "select from prevention_revision where prescription_id=?",
                            t.prescriptionId()),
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
                            !exists(
                                    "select from prevention_plan where farm_id=? and batch_id=? and"
                                            + " code=?",
                                    farm,
                                    p.batchId(),
                                    code(p.code())),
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
                            db.queryForObject(
                                    """
                                    insert into prevention_plan(farm_id,batch_id,code,title,review_required,owner_vet_id,medicated) values(?,?,?,?,?,?,?) returning id
                                    """,
                                    UUID.class,
                                    farm,
                                    p.batchId(),
                                    code(p.code()),
                                    title,
                                    field(p.reviewRequired(), 500),
                                    user.id(),
                                    p.medicated());
                    for (var t : p.targets()) {
                        db.update(
                                """
                                insert into prevention_target(farm_id,plan_id,pen_id,location_version,target_count,window_start,window_end,prescription_id)
                                values(?,?,?,?,?,?,?,?)
                                """,
                                farm,
                                id,
                                t.penId(),
                                t.locationVersion(),
                                t.count(),
                                p.windowStart(),
                                p.windowEnd(),
                                t.prescriptionId());
                    }
                    return id;
                });
    }

    private void route(UUID id, UUID actor, String role) {
        db.update(
                """
                insert into work_item(kind,space,farm_id,source_id,pen_id,role,title,assignee,queue,due_at)
                select 'PREVENTION','FARM',farm_id,id,pen_id,?,left('防疫 · '||title,100),?,case when ?::uuid is null then 'MANAGER' end,window_end
                from prevention_state where id=?
                on conflict(kind,source_id) do update set role=excluded.role,assignee=excluded.assignee,queue=excluded.queue,pen_id=excluded.pen_id,
                due_at=excluded.due_at,round_no=work_item.round_no+1,row_version=work_item.row_version+1,reminded_round=0
                """,
                role,
                actor,
                actor,
                id);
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
                            one(
                                    "select * from prevention_plan where farm_id=? and id=? and"
                                            + " owner_vet_id=?",
                                    farm,
                                    id,
                                    u.id());
                    require(
                            (long) p.get("row_version") == access.version(),
                            412,
                            "VERSION_MISMATCH");
                    require("DRAFT".equals(p.get("status")), 409, "INVALID_TRANSITION");
                    var targets =
                            db.queryForList("select * from prevention_state where plan_id=?", id);
                    for (var t : targets) {
                        require((boolean) t.get("vet_ok"), 403, "ACTION_FORBIDDEN");
                        if (!cancel) require(t.get("blocked") == null, 409, "PREVENTION_CONFLICT");
                    }
                    db.update(
                            "update prevention_plan set status=?,row_version=row_version+1 where"
                                    + " id=?",
                            cancel ? "CANCELLED" : "CONFIRMED",
                            id);
                    db.update(
                            "update prevention_target set"
                                + " status=?,reason=?,row_version=row_version+1 where plan_id=?",
                            cancel ? "CANCELLED" : "READY",
                            cancel ? "DRAFT_CANCELLED" : null,
                            id);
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
                    one(
                            "select id from prevention_target where farm_id=? and id=? for update",
                            farm,
                            id);
                    var t =
                            one(
                                    "select * from prevention_state where farm_id=? and id=?",
                                    farm,
                                    id);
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
                                        && exists(
                                                "select from duty_candidate where account_id=? and"
                                                        + " role='WORKER' and pen_id=?",
                                                actor,
                                                t.get("pen_id")),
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
                                            one(
                                                            "select account_id from duty_candidate"
                                                                + " where farm_id=? and member_id=?"
                                                                + " and pen_id=? and role='WORKER'",
                                                            farm,
                                                            a.memberId(),
                                                            t.get("pen_id"))
                                                    .get("account_id");
                            if (medicated)
                                require(
                                        exists(
                                                "select from prescription where id=? and"
                                                        + " worker_id=? and status='ACTIVE'",
                                                t.get("prescription_id"),
                                                worker),
                                        409,
                                        "RX_INVALID");
                            db.update(
                                    "update prevention_target set"
                                        + " assignee_id=?,status='ASSIGNED',row_version=row_version+1"
                                        + " where id=?",
                                    worker,
                                    id);
                            db.update(
                                    "insert into"
                                        + " prevention_assignment(farm_id,target_id,revision,dispatcher,assignee_id)"
                                        + " values(?,?,?,?,?)",
                                    farm,
                                    id,
                                    t.get("revision"),
                                    actor,
                                    worker);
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
                                            && exists(
                                                    """
                                                    select from prevention_target t join prevention_assignment q on t.id=q.target_id and t.revision=q.revision
                                                    where t.id=? and q.assignee_id=t.assignee_id and q.assigned_at<=? and t.window_start<=? and t.window_end>?
                                                    """,
                                                    id,
                                                    when,
                                                    when,
                                                    when),
                                    422,
                                    "INVALID_TIME");
                            if (medicated && a.completed() > 0)
                                require(
                                        exists(
                                                """
                                                select from prescription p join prescription_event e on e.prescription_id=p.id where p.id=? and p.status in ('EXECUTED','RELEASED')
                                                and e.action='EXECUTE' and e.actor=? and e.occurred_at<=?
                                                """,
                                                t.get("prescription_id"),
                                                actor,
                                                when),
                                        409,
                                        "RX_EXECUTION_REQUIRED");
                            boolean done = a.completed() == remaining;
                            String reason =
                                    done && (a.reason() == null || a.reason().isBlank())
                                            ? null
                                            : field(a.reason(), 500);
                            db.update(
                                    "insert into"
                                        + " prevention_execution(farm_id,target_id,revision,actor,completed,reason,occurred_at)"
                                        + " values(?,?,?,?,?,?,?)",
                                    farm,
                                    id,
                                    t.get("revision"),
                                    actor,
                                    a.completed(),
                                    reason,
                                    when);
                            db.update(
                                    "update prevention_target set"
                                        + " completed=completed+?,status=?,reason=?,row_version=row_version+1"
                                        + " where id=?",
                                    a.completed(),
                                    done ? "REVIEW" : "HOLD",
                                    reason,
                                    id);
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
                                    exists(
                                            "select from prevention_positions(?,?) where pen_id=?",
                                            id,
                                            actor,
                                            a.penId()),
                                    409,
                                    "PREVENTION_CONFLICT");
                            db.update(
                                    """
                                    update prevention_target set pen_id=?,location_version=?,window_start=?,window_end=?,prescription_id=?,assignee_id=null,
                                    revision=revision+1,status='READY',reason=?,row_version=row_version+1 where id=?
                                    """,
                                    a.penId(),
                                    a.locationVersion(),
                                    a.windowStart(),
                                    a.windowEnd(),
                                    a.prescriptionId(),
                                    field(a.reason(), 500),
                                    id);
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
                            db.update(
                                    "update prevention_target set"
                                        + " status=?,review_note=?,reason=case when ? then ? else"
                                        + " reason end,row_version=row_version+1 where id=?",
                                    cancel ? "CANCELLED" : "CLOSED",
                                    note,
                                    cancel,
                                    note,
                                    id);
                            db.update(
                                    "update work_item set"
                                        + " status=?,closed_at=clock_timestamp(),row_version=row_version+1"
                                        + " where kind='PREVENTION' and source_id=? and"
                                        + " status='OPEN'",
                                    cancel ? "CANCELLED" : "DONE",
                                    id);
                            db.update(
                                    "update prevention_plan set"
                                        + " status='CLOSED',row_version=row_version+1 where id=?"
                                        + " and not exists(select from prevention_target where"
                                        + " plan_id=? and status not in ('CLOSED','CANCELLED'))",
                                    plan,
                                    plan);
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
        db.queryForObject(
                "select set_config('muzhi.trace',?,true)", String.class, trace.toString());
        for (var row :
                db.queryForList(
                        """
                        select t.id,t.farm_id,t.status,case when v.vet_ok then v.owner_vet_id end owner_vet_id,
                        case when v.vet_ok then v.blocked else 'VET_INACTIVE' end blocked
                        from prevention_target t join prevention_state v on t.id=v.id
                        join work_item w on w.kind='PREVENTION' and w.source_id=t.id and w.status='OPEN'
                        join farm f on f.id=t.farm_id and f.status='ACTIVE'
                        where t.status in ('ASSIGNED','READY') and (v.blocked is not null or not v.vet_ok)
                        or (t.status in ('HOLD','REVIEW') and w.assignee is distinct from
                            (case when v.vet_ok then v.owner_vet_id end))
                        order by t.window_end,t.id limit 100 for update of t,w skip locked for share of f skip locked
                        """)) {
            UUID id = (UUID) row.get("id");
            if (Set.of("HOLD", "REVIEW").contains(row.get("status"))) {
                route(id, (UUID) row.get("owner_vet_id"), "VET");
                continue;
            }
            db.update(
                    "update prevention_target set status='HOLD',reason=?,row_version=row_version+1"
                            + " where id=?",
                    row.get("blocked"),
                    id);
            route(id, (UUID) row.get("owner_vet_id"), "VET");
            db.update(
                    "insert into audit_event(farm_id,action,subject,reason,request_id)"
                            + " values(?,'PREVENTION_HOLD',?,?,?)",
                    row.get("farm_id"),
                    id,
                    row.get("blocked"),
                    trace);
        }
    }
}
