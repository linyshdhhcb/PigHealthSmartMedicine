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
public class FollowUpService {
    record Review(
            String findings,
            String remaining,
            String nextSteps,
            String decision,
            String conclusion,
            String summary,
            String reason) {}

    private final Access access;
    private final JdbcTemplate db;

    FollowUpService(Access access, JdbcTemplate db) {
        this.access = access;
        this.db = db;
    }

    public UUID apply(UUID farm, UUID id, String action, Review body) {
        var s = access.farm(farm, true);
        var user = s.user();
        access.requireWeb(user);
        return access.command(
                user,
                farm,
                body,
                null,
                () -> {
                    var k =
                            db
                                    .queryForList(
                                            """
                                            select p.* from accessible_case k join case_phase p on p.id=k.id
                                            where k.farm_id=? and k.id=? and k.owner_vet_id=?
                                            """,
                                            farm,
                                            id,
                                            user.id())
                                    .stream()
                                    .findFirst()
                                    .orElseThrow(() -> new ApiError(404, "NOT_FOUND"));
                    long version = access.version();
                    if (action.equals("follow-ups"))
                        require("REVIEW".equals(k.get("phase")), 409, "REVIEW_REQUIRED");
                    if (action.equals("close"))
                        require("READY".equals(k.get("phase")), 409, "REVIEW_REQUIRED");
                    require(
                            db.update(
                                            "update clinical_case set"
                                                + " row_version=row_version+1,updated_at=clock_timestamp()"
                                                + " where id=? and row_version=?",
                                            id,
                                            version)
                                    == 1,
                            412,
                            "VERSION_MISMATCH");
                    var round = k.get("current_round_id");
                    if (action.equals("reopen")) {
                        require("CLOSED".equals(k.get("phase")), 409, "INVALID_TRANSITION");
                        UUID next =
                                db.queryForObject(
                                        "insert into"
                                            + " case_round(farm_id,case_id,round_no,reopened_reason)"
                                            + " values(?,?,?,?) returning id",
                                        UUID.class,
                                        farm,
                                        id,
                                        (int) k.get("round_no") + 1,
                                        field(body.reason(), 240));
                        db.update(
                                "update clinical_case set current_round_id=? where id=?", next, id);
                        assess(id);
                        notifyReporters(id, "REOPEN", next);
                        return next;
                    }
                    require(!"CLOSED".equals(k.get("phase")), 409, "CASE_CLOSED");
                    if (action.equals("close"))
                        require(
                                Boolean.TRUE.equals(
                                        db.queryForObject(
                                                "select not exists(select from prescription where"
                                                    + " case_id=? and status in"
                                                    + " ('DRAFT','PENDING','ACTIVE','PAUSED','EXECUTED'))",
                                                Boolean.class,
                                                id)),
                                409,
                                "RX_OPEN");
                    require(
                            db.queryForObject(
                                    """
                                    select not exists(select from care_plan p left join execution_task t on t.plan_id=p.id
                                    where p.case_id=? and (p.status in ('ACTIVE','PAUSED','DRAFT') or t.status not in ('DONE','CANCELLED')))
                                    """,
                                    Boolean.class,
                                    id),
                            409,
                            "TASKS_REMAIN");
                    require(
                            db.queryForObject(
                                    """
                                    select not exists(select from execution_record r join care_task_scope t on t.id=r.task_id
                                    where t.case_id=? and r.action='LATE' and not exists(select from execution_verification v where v.record_id=r.id))
                                    """,
                                    Boolean.class,
                                    id),
                            409,
                            "HISTORY_PENDING");
                    if (action.equals("follow-ups")) {
                        String decision = field(body.decision(), 16);
                        require(
                                Set.of("READY", "CONTINUE").contains(decision),
                                422,
                                "INVALID_DECISION");
                        UUID review =
                                db.queryForObject(
                                        """
                                        insert into case_follow_up(farm_id,case_id,round_id,author_id,findings,remaining,next_steps,decision,case_version)
                                        values(?,?,?,?,?,?,?,?,?) returning id
                                        """,
                                        UUID.class,
                                        farm,
                                        id,
                                        round,
                                        user.id(),
                                        field(body.findings(), 1000),
                                        field(body.remaining(), 1000),
                                        field(body.nextSteps(), 1000),
                                        decision,
                                        version + 1);
                        if (decision.equals("CONTINUE")) assess(id);
                        return review;
                    }
                    db.update(
                            "update case_round set"
                                + " closed_at=clock_timestamp(),conclusion=?,public_summary=? where"
                                + " id=?",
                            field(body.conclusion(), 1000),
                            field(body.summary(), 500),
                            round);
                    db.update(
                            "update work_item set"
                                + " status='DONE',closed_at=now(),row_version=row_version+1 where"
                                + " kind='CASE' and source_id=?",
                            id);
                    db.update(
                            """
                            update work_item set status='CANCELLED',closed_at=now(),row_version=row_version+1
                            where kind='CONSULT' and status='OPEN' and source_id in(select id from consultation where case_id=?)
                            """,
                            id);
                    db.update(
                            "update consultation set revoked_at=clock_timestamp() where case_id=?"
                                    + " and revoked_at is null",
                            id);
                    notifyReporters(id, "CLOSE", (UUID) round);
                    return id;
                });
    }

    private void assess(UUID id) {
        db.update(
                """
                update work_item set status='OPEN',closed_at=null,title='病例重新评估',due_at=now()+interval '24 hours',
                round_no=round_no+1,row_version=row_version+1 where kind='CASE' and source_id=?
                """,
                id);
    }

    private void notifyReporters(UUID id, String action, UUID round) {
        db.update(
                """
                insert into notification(work_id,recipient,event,round_no)
                select w.id,i.reporter,?,w.round_no from case_incident l join incident i on i.id=l.incident_id
                join work_item w on w.kind='INCIDENT' and w.source_id=i.id where l.case_id=? and l.ended_at is null
                on conflict do nothing
                """,
                "TRIAGE_CASE_" + action + "_" + round,
                id);
    }
}
