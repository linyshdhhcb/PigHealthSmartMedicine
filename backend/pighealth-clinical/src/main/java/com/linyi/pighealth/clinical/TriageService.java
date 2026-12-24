package com.linyi.pighealth.clinical;

import static com.linyi.pighealth.system.ApiError.*;

import com.linyi.pighealth.system.Access;
import com.linyi.pighealth.system.ApiError;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

@Service
@Transactional
public class TriageService {
    record Decision(
            String reason, String feedback, UUID memberId, UUID targetIncidentId, UUID caseId) {}

    private final Access access;
    private final JdbcTemplate db;

    TriageService(Access access, JdbcTemplate db) {
        this.access = access;
        this.db = db;
    }

    public Object cases(UUID farm) {
        var user = access.farm(farm, false).user().id();
        return db.queryForList(
                """
                select id,case_no as "caseNo",created_at as "createdAt" from open_clinical_case
                where farm_id=? and owner_vet_id=? order by updated_at desc
                """,
                farm,
                user);
    }

    private UUID lookup(String sql, Object... args) {
        return db.queryForList(sql, UUID.class, args).stream()
                .findFirst()
                .orElseThrow(() -> new ApiError(404, "NOT_FOUND"));
    }

    public UUID apply(UUID farm, UUID id, String action, Decision body) {
        var s = access.farm(farm, true);
        var actor = s.user().id();
        if (action.equals("info-reassign")) s.manage();
        if (!action.equals("claim")) field(body.reason(), 240);
        // Clinical free text belongs only in the restricted event history.
        return access.command(
                s.user(),
                farm,
                body,
                null,
                () -> {
                    // Read the joined views in a fresh statement after waiting for the winner.
                    lookup(
                            "select id from work_item where farm_id=? and source_id=? and"
                                + " kind='INCIDENT' for update",
                            farm,
                            id);
                    var t =
                            db
                                    .queryForList(
                                            """
                                            select t.* from triage_source t
                                            where t.farm_id=? and t.id=?
                                            """,
                                            farm,
                                            id)
                                    .stream()
                                    .findFirst()
                                    .orElseThrow(() -> new ApiError(404, "NOT_FOUND"));
                    UUID reporter = (UUID) t.get("reporter"), pen = (UUID) t.get("pen_id");
                    if (action.equals("claim")
                            && t.get("assignee") != null
                            && !actor.equals(t.get("assignee"))) {
                        var winner =
                                db.queryForList(
                                        """
                                        select a.login_norm from triage_conflict c
                                        join on_call v on v.account_id=c.candidate and v.farm_id=? and v.pen_id=?
                                        join account a on a.id=?
                                        where c.work_id=? and c.candidate=? and c.previous_version=?
                                        """,
                                        String.class,
                                        farm,
                                        pen,
                                        t.get("assignee"),
                                        t.get("work_id"),
                                        actor,
                                        (long) t.get("row_version") - 1);
                        if (!winner.isEmpty()
                                && access.version() == (long) t.get("row_version") - 1)
                            throw new ApiError.ClaimConflict(winner.getFirst());
                    }
                    if (action.equals("request-review")) {
                        require(actor.equals(reporter), 404, "NOT_FOUND");
                        if (!s.manager())
                            lookup(
                                    "select account_id from duty_candidate where farm_id=? and"
                                            + " pen_id=? and account_id=?",
                                    farm,
                                    pen,
                                    actor);
                    } else if (!action.equals("info-reassign")) {
                        lookup(
                                "select id from triage_actor where farm_id=? and id=? and"
                                        + " account_id=?",
                                farm,
                                id,
                                actor);
                    }
                    require(
                            (long) t.get("row_version") == access.version(),
                            412,
                            "VERSION_MISMATCH");
                    String stage = (String) t.get("progress");
                    String next =
                            switch (action) {
                                case "claim" -> transition(stage, "IN_TRIAGE", "WAITING");
                                case "transfer" ->
                                        transition(
                                                stage,
                                                "WAITING",
                                                "WAITING",
                                                "IN_TRIAGE",
                                                "REVIEW",
                                                "NEEDS_INFO");
                                case "request-info" -> transition(stage, "NEEDS_INFO", "IN_TRIAGE");
                                case "info-reassign" ->
                                        transition(stage, "NEEDS_INFO", "NEEDS_INFO");
                                case "request-review" -> transition(stage, "REVIEW", "CLOSED");
                                case "reopen" -> transition(stage, "IN_TRIAGE", "REVIEW");
                                case "close" -> transition(stage, "CLOSED", "IN_TRIAGE", "REVIEW");
                                case "link" -> transition(stage, "DUPLICATE", "IN_TRIAGE");
                                case "open-case" -> transition(stage, "IN_CASE", "IN_TRIAGE");
                                default -> throw new ApiError(400, "INVALID_REQUEST");
                            };
                    if (next.equals("NEEDS_INFO")) request(farm, id, pen, reporter, action, body);
                    if (next.equals("IN_CASE")) open(farm, id, actor, body.caseId());
                    UUID target = null;
                    if (next.equals("DUPLICATE")) {
                        target =
                                lookup(
                                        """
                                        select t.id from triage_source t join triage_actor a on a.id=t.id
                                        where t.farm_id=? and t.id=? and a.account_id=? and t.id<>?
                                        and t.stage in ('IN_TRIAGE','NEEDS_INFO','IN_CASE')
                                        """,
                                        farm,
                                        body.targetIncidentId(),
                                        actor,
                                        id);
                        require(
                                db.queryForObject(
                                        "select not exists(select from incident where"
                                                + " duplicate_of_id=?)",
                                        Boolean.class,
                                        id),
                                409,
                                "HAS_DUPLICATES");
                    }
                    boolean done = Set.of("DUPLICATE", "CLOSED", "IN_CASE").contains(next);
                    db.update(
                            """
                            update incident set status=?,duplicate_of_id=?,feedback=?,
                            first_accepted_at=case when ? then coalesce(first_accepted_at,clock_timestamp()) else first_accepted_at end,
                            closed_at=case when ? then clock_timestamp() end where id=?
                            """,
                            next,
                            target,
                            next.equals("CLOSED") ? field(body.feedback(), 500) : null,
                            action.equals("claim"),
                            done,
                            id);
                    boolean transfer = action.equals("transfer");
                    if (transfer)
                        db.update(
                                "update work_item set"
                                    + " status='CANCELLED',closed_at=now(),row_version=row_version+1"
                                    + " where kind='INFO' and source_id=? and status='OPEN'",
                                id);
                    boolean route =
                            transfer || action.equals("claim") || action.equals("request-review");
                    db.update(
                            """
                            update work_item set status=?,closed_at=case when ? then now() end,
                            assignee=?,queue=?,row_version=row_version+1,round_no=round_no+? where id=?
                            """,
                            done ? "DONE" : "OPEN",
                            done,
                            transfer ? null : action.equals("claim") ? actor : t.get("assignee"),
                            transfer ? "MANAGER" : null,
                            route ? 1 : 0,
                            t.get("work_id"));
                    db.update(
                            "insert into"
                                + " incident_event(farm_id,incident_id,actor_id,action,note,feedback)"
                                + " values(?,?,?,?,?,?)",
                            farm,
                            id,
                            actor,
                            action.toUpperCase(Locale.ROOT).replace('-', '_'),
                            action.equals("claim") ? null : body.reason(),
                            next.equals("CLOSED") ? body.feedback() : null);
                    return id;
                });
    }

    private String transition(String stage, String next, String... allowed) {
        require(Arrays.asList(allowed).contains(stage), 409, "INVALID_TRANSITION");
        return next;
    }

    private void request(
            UUID farm, UUID id, UUID pen, UUID reporter, String action, Decision body) {
        boolean replace = action.equals("info-reassign");
        var candidates =
                db.queryForList(
                        """
                        select account_id,role from duty_candidate where farm_id=? and pen_id=? and
                        ((? and member_id=? and role='WORKER') or (not ? and account_id=?)) order by role desc
                        """,
                        farm,
                        pen,
                        replace,
                        body.memberId(),
                        replace,
                        reporter);
        require(!replace || !candidates.isEmpty(), 422, "INVALID_ASSIGNEE");
        Object who = candidates.isEmpty() ? null : candidates.getFirst().get("account_id");
        if (who == null
                && db.queryForObject(
                        "select exists(select from farm_supervisor where farm_id=? and"
                                + " account_id=?)",
                        Boolean.class,
                        farm,
                        reporter)) who = reporter;
        db.update(
                """
                insert into work_item(farm_id,space,kind,source_id,title,assignee,queue,role,pen_id,priority,due_at)
                select farm_id,space,'INFO',source_id,'补充异常信息',?,?,?,?,priority,due_at from work_item
                where kind='INCIDENT' and source_id=?
                on conflict(kind,source_id) do update set assignee=excluded.assignee,queue=excluded.queue,
                role=excluded.role,status='OPEN',closed_at=null,row_version=work_item.row_version+1,round_no=work_item.round_no+1
                """,
                who,
                who == null ? "MANAGER" : null,
                candidates.isEmpty() ? "WORKER" : candidates.getFirst().get("role"),
                pen,
                id);
    }

    private void open(UUID farm, UUID id, UUID actor, UUID existing) {
        UUID key;
        if (existing == null) {
            key =
                    db.queryForObject(
                            "insert into clinical_case(farm_id,owner_vet_id) values(?,?) returning"
                                    + " id",
                            UUID.class,
                            farm,
                            actor);
            UUID round =
                    db.queryForObject(
                            "insert into case_round(farm_id,case_id,round_no) values(?,?,1)"
                                    + " returning id",
                            UUID.class,
                            farm,
                            key);
            db.update("update clinical_case set current_round_id=? where id=?", round, key);
        } else {
            key =
                    lookup(
                            "select id from open_clinical_case where farm_id=? and id=? and"
                                    + " owner_vet_id=?",
                            farm,
                            existing,
                            actor);
            db.update(
                    "update clinical_case set updated_at=now(),row_version=row_version+1 where"
                            + " id=?",
                    key);
        }
        db.update(
                "insert into case_incident(farm_id,case_id,incident_id) values(?,?,?)",
                farm,
                key,
                id);
    }
}
