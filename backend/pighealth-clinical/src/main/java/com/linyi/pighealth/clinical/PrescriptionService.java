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
    private final JdbcTemplate db;

    PrescriptionService(Access access, JdbcTemplate db) {
        this.access = access;
        this.db = db;
    }

    private Map<String, Object> one(String sql, Object... args) {
        return db.queryForList(sql, args).stream()
                .findFirst()
                .orElseThrow(() -> new ApiError(404, "NOT_FOUND"));
    }

    public Object list(UUID farm, UUID id) {
        UUID actor = access.farm(farm, false).user().id();
        var rows =
                db.queryForList(
                        """
                        with visible as (
                        select s.*,exists(select from rx_custodian x where x.id=s.id and x.responsible_id=?) responsible,author_id=? and exists(select from duty_candidate c where c.account_id=s.author_id and c.role='VET' and c.pen_id=s.pen_id) as author,
                        reviewer_id=? and reviewer_ok as reviewer,
                        worker_id=? and worker_ok and status in ('ACTIVE','PAUSED','EXECUTED','RELEASED','WITHDRAWN')
                        and exists(select from prescription_review v where v.prescription_id=s.id and v.decision='APPROVE') as worker
                        from rx_state s where s.farm_id=? and (?::uuid is null or s.id=?))
                        select id,case_no as "caseNo",case_id as "caseId",revision,status,row_version as "rowVersion",valid_until as "validUntil",
                        author,responsible,coalesce(reviewer,false) reviewer,worker,house,pen,batch,blocked,
                        pen_id as "targetPenId",location_version as "locationVersion",
                        (select login_norm from account where id=r.worker_id) as assignee,
                        (select login_norm from account where id=r.reviewer_id) as "reviewerName",
                        case when author or reviewer or responsible then basis end as basis,
                        case when author or reviewer or responsible then (select body from case_note where id=r.confirmation_id) end as confirmation,
                        case when author or reviewer or responsible then reason end reason,restrictions,
                        case when author or reviewer or responsible or (status='ACTIVE' and blocked is null) then
                        (select jsonb_agg(jsonb_build_object('title',m.title,'revision',m.revision,'medicineRevisionId',m.id,
                        'requirements',l.requirements,'cautions',m.cautions) order by m.title,m.id)::text
                        from prescription_line l join catalog_revision m on m.id=l.medicine_revision_id where l.prescription_id=r.id) end as lines,
                        (select v.reason from prescription_review v where v.prescription_id=r.id and (r.author or r.reviewer or r.responsible)) as "reviewReason",
                        (select jsonb_agg(jsonb_build_object('action',e.action,'evidence',e.evidence,'occurredAt',e.occurred_at,'actor',a.login_norm,
                        'lots',coalesce((select jsonb_agg(jsonb_build_object('medicineRevisionId',l.medicine_revision_id,
                        'title',m.title,'revision',m.revision,'lotNo',l.lot_no) order by m.title,m.id,l.lot_no)
                        from prescription_lot l join catalog_revision m on m.id=l.medicine_revision_id
                        where l.prescription_id=e.prescription_id and l.action=e.action),'[]'::jsonb))
                        order by e.created_at)::text from prescription_event e join account a on a.id=e.actor where e.prescription_id=r.id) as events
                        from visible r where author or reviewer or responsible or worker order by created_at desc
                        """,
                        actor,
                        actor,
                        actor,
                        actor,
                        farm,
                        id,
                        id);
        if (id == null) return rows;
        require(!rows.isEmpty(), 404, "NOT_FOUND");
        var result = rows.getFirst();
        if (Boolean.TRUE.equals(result.get("author")))
            result.put(
                    "candidates",
                    db.queryForList(
                            """
                            select c.member_id as "memberId",c.login_norm login from duty_candidate c join rx_scope p on p.pen_id=c.pen_id and p.farm_id=c.farm_id
                            where p.id=? and c.role='VET' and c.account_id<>p.author_id order by c.login_norm
                            """,
                            id));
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
                            one(
                                    """
                                    select k.current_round_id,k.row_version,c.account_id,hp.pen_id,
                                    jsonb_build_object('house_name',hp.house_name,'pen_name',hp.pen_name,
                                    'batch_code',hp.batch_code,'head_count',hp.head_count)::text as snapshot from accessible_case k
                                    join case_round r on r.id=k.current_round_id and r.closed_at is null
                                    join current_confirmation n on n.round_id=r.id and n.author_id=k.owner_vet_id and n.id=?
                                    join case_incident l on l.case_id=k.id and l.ended_at is null join incident i on i.id=l.incident_id
                                    join lateral plan_positions(k.id,k.owner_vet_id) hp on hp.incident_id=i.id
                                    and hp.pen_id=coalesce(?::uuid,i.pen_id) and hp.location_version=?
                                    join duty_candidate c on c.farm_id=k.farm_id and c.role='WORKER' and c.pen_id=hp.pen_id and c.member_id=?
                                    where k.farm_id=? and k.id=? and k.owner_vet_id=? and i.id=?
                                    """,
                                    d.confirmationId(),
                                    d.targetPenId(),
                                    d.locationVersion(),
                                    d.workerMemberId(),
                                    farm,
                                    caseId,
                                    user.id(),
                                    d.incidentId());
                    require(
                            (long) target.get("row_version") == access.version(),
                            412,
                            "VERSION_MISMATCH");
                    require(
                            Boolean.TRUE.equals(
                                    db.queryForObject(
                                            "select not exists(select from prescription where"
                                                + " case_id=? and incident_id=? and status in"
                                                + " ('DRAFT','PENDING','ACTIVE','PAUSED','EXECUTED'))",
                                            Boolean.class,
                                            caseId,
                                            d.incidentId())),
                            409,
                            "RX_OPEN");
                    UUID id =
                            db.queryForObject(
                                    """
                                    insert into prescription(farm_id,case_id,round_id,incident_id,confirmation_id,location_version,revision,author_id,worker_id,basis,restrictions,valid_until,target_pen_id,target_snapshot)
                                    values(?,?,?,?,?,?,(select coalesce(max(revision),0)+1 from prescription where case_id=?),?,?,?,?,?,?,?::jsonb) returning id
                                    """,
                                    UUID.class,
                                    farm,
                                    caseId,
                                    target.get("current_round_id"),
                                    d.incidentId(),
                                    d.confirmationId(),
                                    d.locationVersion(),
                                    caseId,
                                    user.id(),
                                    target.get("account_id"),
                                    field(d.basis(), 1000),
                                    field(d.restrictions(), 1000),
                                    d.validUntil(),
                                    target.get("pen_id"),
                                    target.get("snapshot"));
                    Set<UUID> seen = new HashSet<>();
                    for (Line l : d.lines()) {
                        require(
                                l != null
                                        && l.medicineRevisionId() != null
                                        && seen.add(l.medicineRevisionId()),
                                422,
                                "INVALID_PRESCRIPTION");
                        require(
                                db.update(
                                                """
                                                insert into prescription_line(farm_id,prescription_id,medicine_revision_id,requirements)
                                                select ?,?,id,? from catalog_state where id=? and kind='MEDICINE' and status='PUBLISHED' and valid
                                                """,
                                                farm,
                                                id,
                                                field(l.requirements(), 1000),
                                                l.medicineRevisionId())
                                        == 1,
                                409,
                                "MEDICINE_CHANGED");
                    }
                    touch(caseId, id);
                    return id;
                });
    }

    private void touch(Object caseId, UUID id) {
        db.update(
                "update clinical_case set row_version=row_version+1,updated_at=clock_timestamp()"
                        + " where id=?",
                caseId);
        db.queryForList(
                "select deliver_work(w,?) from work_item w where w.kind='CASE' and w.source_id=?",
                "RX_" + id + "_" + UUID.randomUUID(),
                caseId);
    }

    private void task(UUID farm, UUID id, Object pen, Object account, boolean review, Object due) {
        db.update(
                """
                insert into work_item(farm_id,space,kind,source_id,title,assignee,role,pen_id,due_at)
                values(?,'FARM',?,?,?,?,?,?,?)
                on conflict(kind,source_id) do update set assignee=excluded.assignee,round_no=work_item.round_no+1,row_version=work_item.row_version+1
                """,
                farm,
                review ? "RX_REVIEW" : "RX_EXECUTION",
                id,
                review ? "处方独立复核" : "用药执行核对",
                account,
                review ? "VET" : "WORKER",
                pen,
                due);
    }

    private void finish(UUID id, String status) {
        db.update(
                "update work_item set"
                        + " status=?,closed_at=clock_timestamp(),row_version=row_version+1 where"
                        + " source_id=? and kind in ('RX_REVIEW','RX_EXECUTION') and status='OPEN'",
                status,
                id);
    }

    private Set<Lot> checkedLots(UUID prescription, List<Lot> lots) {
        if (lots == null || lots.isEmpty()) return Set.of();
        require(lots.size() <= 100, 422, "INVALID_LOTS");
        var expected =
                new HashSet<>(
                        db.queryForList(
                                "select medicine_revision_id from prescription_line where"
                                        + " prescription_id=?",
                                UUID.class,
                                prescription));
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
            db.update(
                    "insert into prescription_lot(prescription_id,medicine_revision_id,lot_no)"
                            + " values(?,?,?)",
                    prescription,
                    lot.medicineRevisionId(),
                    lot.lotNo());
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
                    db.queryForList(
                            "select m.id from prescription_line l join catalog_revision m on"
                                    + " m.id=l.medicine_revision_id where l.farm_id=? and"
                                    + " l.prescription_id=? order by m.id for share of m",
                            farm,
                            id);
                    one(
                            "select id from prescription where farm_id=? and id=? for update",
                            farm,
                            id);
                    var p = one("select * from rx_state where farm_id=? and id=?", farm, id);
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
                                !db.queryForList(
                                                "select id from rx_custodian where id=? and"
                                                        + " responsible_id=?",
                                                id,
                                                actor)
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
                                        one(
                                                        "select account_id from duty_candidate"
                                                            + " where farm_id=? and member_id=? and"
                                                            + " pen_id=? and role='VET'",
                                                        farm,
                                                        a.reviewerMemberId(),
                                                        pen)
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
                            db.update(
                                    "insert into"
                                        + " prescription_review(farm_id,prescription_id,author_id,reviewer_id,decision,reason)"
                                        + " values(?,?,?,?,?,?)",
                                    farm,
                                    id,
                                    author,
                                    reviewer,
                                    approve ? "APPROVE" : "RETURN",
                                    reason);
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
                                                    db.queryForObject(
                                                            "select created_at<=? from"
                                                                    + " prescription_review where"
                                                                    + " prescription_id=? and"
                                                                    + " decision='APPROVE'",
                                                            Boolean.class,
                                                            time,
                                                            id)),
                                    422,
                                    "INVALID_TIME");
                            db.update(
                                    "insert into"
                                        + " prescription_event(farm_id,prescription_id,actor,action,evidence,occurred_at)"
                                        + " values(?,?,?,?,?,?)",
                                    farm,
                                    id,
                                    actor,
                                    action.toUpperCase(Locale.ROOT),
                                    field(a.reason(), 1000),
                                    time);
                            if (execute) saveLots(id, lots);
                            if (action.equals("block")) reason = "EXECUTION_BLOCKED";
                            next = release ? "RELEASED" : execute ? "EXECUTED" : "PAUSED";
                            finish(id, execute ? "DONE" : "CANCELLED");
                        }
                        default -> throw new ApiError(400, "INVALID_REQUEST");
                    }
                    db.update(
                            "update prescription set"
                                + " status=?,reviewer_id=?,reason=?,row_version=row_version+1 where"
                                + " id=?",
                            next,
                            reviewer,
                            reason,
                            id);
                    if (!"PAUSED".equals(next)) touch(p.get("case_id"), id);
                    return id;
                });
    }
}
