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
public class CaseService {
    record Step(UUID memberId, String body, String feedbackRequired, OffsetDateTime dueAt) {}

    record Input(
            UUID memberId,
            UUID consultationId,
            String kind,
            String body,
            OffsetDateTime expiresAt,
            UUID incidentId,
            UUID targetPenId,
            Long locationVersion,
            String feedbackRequired,
            OffsetDateTime dueAt,
            OffsetDateTime followUpDueAt,
            String reason,
            Long caseVersion,
            List<Step> additionalTasks) {}

    private final JdbcTemplate db;
    private final Access access;

    CaseService(JdbcTemplate db, Access access) {
        this.db = db;
        this.access = access;
    }

    private static final String CASES =
            """
            with actor as (select ?::uuid uid)
            select phase.phase,phase.round_no as "roundNo",k.id,k.case_no as "caseNo",k.row_version as "rowVersion",k.current_round_id as "roundId",
            k.owner_vet_id=uid as owner,k.updated_at as "updatedAt",a.login_norm as vet,
            (select p.status from care_plan p where p.case_id=k.id and p.status in ('ACTIVE','PAUSED')) as "planStatus",
            (select q.id from active_consultation q where q.case_id=k.id and q.invited_vet_id=uid limit 1) as "consultationId"
            from actor,accessible_case k join case_phase phase on phase.id=k.id join account a on a.id=k.owner_vet_id
            where k.farm_id=? and (k.owner_vet_id=uid or exists(select from active_consultation q where q.case_id=k.id and q.invited_vet_id=uid))
            """;

    private Map<String, Object> one(String sql, Object... args) {
        return db.queryForList(sql, args).stream()
                .findFirst()
                .orElseThrow(() -> new ApiError(404, "NOT_FOUND"));
    }

    public Object list(UUID farm) {
        return db.queryForList(
                CASES + " order by k.updated_at desc", access.farm(farm, false).user().id(), farm);
    }

    public Object ownerAccess(UUID farm, UUID id) {
        var actor = access.farm(farm, false).user().id();
        return one(
                """
                select k.id as "caseId",30000 as "remainingMs" from accessible_case k
                where k.farm_id=? and k.id=? and k.owner_vet_id=?
                """,
                farm,
                id,
                actor);
    }

    public Object consultationAccess(UUID farm, UUID id, UUID invitation) {
        var actor = access.farm(farm, false).user().id();
        return one(
                """
                select q.id as "consultationId",
                    floor(extract(epoch from (q.expires_at-statement_timestamp()))*1000)::bigint as "remainingMs"
                from active_consultation q join accessible_case k on k.id=q.case_id and k.farm_id=q.farm_id
                where q.farm_id=? and q.case_id=? and q.id=? and q.invited_vet_id=?
                """,
                farm,
                id,
                invitation,
                actor);
    }

    public Object detail(UUID farm, UUID id) {
        var actor = access.farm(farm, false).user().id();
        var row = one(CASES + " and k.id=?", actor, farm, id);
        boolean owner = (boolean) row.get("owner");
        row.put(
                "rounds",
                db.queryForList(
                        """
                        select round_no as "roundNo",opened_at as "openedAt",closed_at as "closedAt",conclusion,public_summary as summary,reopened_reason as reason
                        from case_round where case_id=? order by round_no desc
                        """,
                        id));
        row.put(
                "reviews",
                db.queryForList(
                        """
                        select u.id,r.round_no as "roundNo",findings,remaining,next_steps as "nextSteps",decision,reviewed_at as "reviewedAt"
                        from case_follow_up u join case_round r on r.id=u.round_id where u.case_id=? order by u.reviewed_at desc
                        """,
                        id));
        if (owner)
            row.put(
                    "tasks",
                    db.queryForList(
                            """
                            select t.id,t.revision,t.ordinal,t.due_at as "dueAt",t.status,t.login_norm as worker,t.current_status as "workStatus",
                            t.plan_status as "planStatus",
                            (select count(*) from execution_record e where e.task_id=t.id and e.action='LATE'
                              and not exists(select from execution_verification v where v.record_id=e.id)) as "pendingVerifications"
                            from care_task_scope t
                            where t.case_id=? order by t.revision desc,t.ordinal
                            """,
                            id));
        row.put(
                "sources",
                db.queryForList(
                        """
                                               select i.id,i.record_id as "recordId",i.description,i.occurred_at as "occurredAt",i.pen_id as "penId",
                                               i.snapshot->>'batch_code' batch,i.snapshot->>'pen_name' pen,i.snapshot->>'house_name' house,
                                               h.location_version as "locationVersion",h.head_count as stock,r.observed_count as "observedCount",r.notes as "inspectionNotes",
                        (select string_agg(x.changes,E'\\n' order by x.created_at) from inspection_correction x where x.record_id=r.id) corrections,
                                               (select string_agg(s.description,E'\\n' order by s.created_at) from incident_supplement s where s.incident_id=i.id) supplements
                                               from case_incident l join incident i on i.id=l.incident_id
                                               left join inspection_record r on r.id=i.record_id left join health_position h on h.farm_id=l.farm_id and h.pen_id=i.pen_id and h.batch_id=i.batch_id
                                               where l.case_id=? and l.ended_at is null order by l.linked_at
                        """,
                        id));
        row.put(
                "files",
                db.queryForList(
                        """
                        select f.id,f.incident_id as "incidentId" from health_file f join case_incident l on l.incident_id=f.incident_id
                        where l.case_id=? and l.ended_at is null order by f.created_at
                        """,
                        id));
        if (owner)
            row.put(
                    "animals",
                    db.queryForList(
                            """
                            select distinct h.id,h.ear_tag as "earTag",ac.incident_id as "incidentId" from animal_case ac
                            join animal_history h on h.id=ac.animal_id and h.to_at is null
                            join duty_candidate c on c.pen_id=h.pen_id and c.role='VET' and c.account_id=?
                            where ac.case_id=? and ac.farm_id=? order by "earTag"
                            """,
                            actor,
                            id,
                            farm));
        row.put(
                "notes",
                db.queryForList(
                        """
                        select n.id,n.round_id as "roundId",case when ? or n.author_id=? then n.consultation_id end as "consultationId",n.kind,n.body,a.login_norm author,n.created_at as "createdAt",
                        exists(select from current_confirmation cc where cc.id=n.id) as "currentConfirmation",
                        w.adoption_id is not null as "needsReview",array_to_string(b.selected_evidence,',') as evidence
                        from case_note n join account a on a.id=n.author_id
                        left join case_adoption b on b.note_id=n.id left join adoption_warning w on w.adoption_id=b.id
                        where n.case_id=? order by n.created_at desc,n.id desc
                        """,
                        owner,
                        actor,
                        id));
        row.put(
                "consultations",
                db.queryForList(
                        """
                        select q.id,q.purpose,a.login_norm vet,q.expires_at as "expiresAt",q.revoked_at as "revokedAt",
                        exists(select from active_consultation v where v.id=q.id) active
                        from consultation q join account a on a.id=q.invited_vet_id where q.case_id=? and (? or q.invited_vet_id=?) order by q.created_at desc
                        """,
                        id,
                        owner,
                        actor));
        var plans =
                db.queryForList(
                        """
                        select p.id,p.revision,p.status,p.content,p.row_version as "rowVersion",p.change_reason as reason,p.feedback_required as "feedbackRequired",
                        p.due_at as "dueAt",p.follow_up_due_at as "followUpDueAt",p.incident_id as "incidentId",p.signed_at as "signedAt",
                        coalesce(p.target_pen_id,i.pen_id) as "targetPenId",p.location_version as "locationVersion",
                        coalesce(p.target_snapshot,i.snapshot)->>'house_name' as "targetHouse",
                        coalesce(p.target_snapshot,i.snapshot)->>'pen_name' as "targetPen",
                        p.confirmation_id as "confirmationId",a.login_norm worker from care_plan p join incident i on i.id=p.incident_id left join account a on a.id=p.worker_id
                        where p.case_id=? and (? or p.signed_at is not null) order by p.revision desc
                        """,
                        id,
                        owner);
        var extra =
                db
                        .queryForList(
                                """
                                select t.plan_id as "planId",t.ordinal,t.content,t.feedback_required as "feedbackRequired",
                                t.due_at as "dueAt",a.login_norm worker from plan_step t join care_plan p on p.id=t.plan_id
                                left join account a on a.id=t.worker_id where p.case_id=? and t.ordinal>1 and (? or p.signed_at is not null) order by t.ordinal
                                """,
                                id,
                                owner)
                        .stream()
                        .collect(java.util.stream.Collectors.groupingBy(x -> x.get("planId")));
        for (var p : plans) p.put("additionalTasks", extra.getOrDefault(p.get("id"), List.of()));
        row.put("plans", plans);
        if (owner) {
            row.put(
                    "positions",
                    db.queryForList(
                            """
                            select incident_id as "incidentId",pen_id as "penId",house_name as house,pen_name as pen,
                            batch_code as batch,head_count as stock,location_version as "locationVersion",original
                            from plan_positions(?,?) order by original desc,house_name,pen_name,pen_id
                            """,
                            id,
                            actor));
        }
        if (owner)
            row.put(
                    "people",
                    db.queryForList(
                            """
                            select distinct c.member_id as "memberId",c.login_norm login,c.role,case when c.role='WORKER' then c.pen_id end as "penId"
                            from duty_candidate c where c.farm_id=? and ((c.role='VET' and c.account_id<>?) or
                            (c.role='WORKER' and exists(select from plan_positions(?,?) h where h.pen_id=c.pen_id)))
                            """,
                            farm,
                            actor,
                            id,
                            actor));
        return row;
    }

    record Adoption(
            UUID messageId, List<String> selectedEvidence, String editedText, boolean confirmed) {}

    public UUID adopt(UUID farm, UUID id, Adoption input) {
        var u = access.farm(farm, true).user();
        return access.command(
                u,
                farm,
                input,
                null,
                () -> {
                    var row = one(CASES + " and k.id=?", u.id(), farm, id);
                    require((boolean) row.get("owner"), 403, "ACTION_FORBIDDEN");
                    require(!"CLOSED".equals(row.get("phase")), 409, "CASE_CLOSED");
                    var keys = input.selectedEvidence();
                    require(
                            input.confirmed()
                                    && keys != null
                                    && keys.contains("D1")
                                    && keys.size() <= 6
                                    && new HashSet<>(keys).size() == keys.size(),
                            422,
                            "EVIDENCE_REQUIRED");
                    long version = access.version();
                    var source =
                            one(
                                    """
                                    select b.case_version from readable_facts b join answer_run r on r.message_id=b.message_id
                                    where b.message_id=? and b.case_id=? and b.round_id=? and b.owner_id=? and b.farm_id=?
                                    and r.status='COMPLETED' and r.chat_id is not null
                                    """,
                                    input.messageId(),
                                    id,
                                    row.get("roundId"),
                                    u.id(),
                                    farm);
                    require(version == (long) source.get("case_version"), 412, "VERSION_MISMATCH");
                    db.queryForList(
                            """
                            select d.id from document_revision d join message_citation k on k.revision_id=d.id
                            where k.message_id=? order by d.id for share of d
                            """,
                            input.messageId());
                    var allowed =
                            db.queryForList(
                                    """
                                    select v.key from visible_citations(?,?,?,?,?) v where not v.archived
                                    """,
                                    String.class,
                                    u.sessionId(),
                                    u.id(),
                                    farm,
                                    u.contextVersion(),
                                    input.messageId());
                    require(
                            allowed.size()
                                            == db.queryForObject(
                                                    "select count(*) from message_citation where"
                                                            + " message_id=?",
                                                    Integer.class,
                                                    input.messageId())
                                    && keys.stream()
                                            .allMatch(k -> "D1".equals(k) || allowed.contains(k)),
                            409,
                            "EVIDENCE_CHANGED");
                    var mentions =
                            java.util.regex.Pattern.compile("\\[([KD]\\d+)\\]")
                                    .matcher(field(input.editedText(), 2000));
                    while (mentions.find())
                        require(keys.contains(mentions.group(1)), 422, "CITATION_NOT_SELECTED");
                    bump(id, version);
                    var note =
                            db.queryForObject(
                                    """
                                    insert into case_note(farm_id,case_id,round_id,kind,author_id,body) values(?,?,?,'AI_DRAFT',?,?) returning id
                                    """,
                                    UUID.class,
                                    farm,
                                    id,
                                    row.get("roundId"),
                                    u.id(),
                                    field(input.editedText(), 2000));
                    return db.queryForObject(
                            """
                            insert into case_adoption(farm_id,case_id,round_id,note_id,message_id,selected_evidence,confirmed_by)
                            values(?,?,?,?,?,?::text[],?) returning id
                            """,
                            UUID.class,
                            farm,
                            id,
                            row.get("roundId"),
                            note,
                            input.messageId(),
                            keys.toArray(String[]::new),
                            u.id());
                });
    }

    private void bump(UUID id, Long version) {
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
    }

    public UUID change(UUID farm, UUID id, String action, Input in) {
        var s = access.farm(farm, true);
        var actor = s.user().id();
        boolean opinion = action.equals("notes") && "OPINION".equals(in.kind());
        // Check the original invitation before looking up a command receipt, too.
        if (opinion)
            one(
                    """
                    select q.id from active_consultation q join accessible_case k on k.id=q.case_id and k.farm_id=q.farm_id
                    where q.farm_id=? and q.case_id=? and q.id=? and q.invited_vet_id=?
                    """,
                    farm,
                    id,
                    in.consultationId(),
                    actor);
        return access.command(
                s.user(),
                farm,
                in,
                null,
                () -> {
                    var row = one(CASES + " and k.id=?", actor, farm, id);
                    require(!"CLOSED".equals(row.get("phase")), 409, "CASE_CLOSED");
                    boolean owner = (boolean) row.get("owner");
                    require(
                            owner || action.equals("notes") && "OPINION".equals(in.kind()),
                            403,
                            "ACTION_FORBIDDEN");
                    UUID round = (UUID) row.get("roundId");
                    if (action.equals("plans")) return draft(farm, id, round, actor, in);
                    bump(id, access.version());
                    return switch (action) {
                        case "notes" -> {
                            require(
                                    List.of("FACT", "QUESTION", "CONFIRMATION", "OPINION")
                                                    .contains(field(in.kind(), 20))
                                            && owner != "OPINION".equals(in.kind()),
                                    422,
                                    "INVALID_KIND");
                            require(
                                    !opinion
                                            || in.consultationId()
                                                    .equals(row.get("consultationId")),
                                    404,
                                    "NOT_FOUND");
                            var note =
                                    db.queryForObject(
                                            """
                                            insert into case_note(farm_id,case_id,round_id,kind,author_id,body,consultation_id)
                                            values(?,?,?,?,?,?,?) returning id
                                            """,
                                            UUID.class,
                                            farm,
                                            id,
                                            round,
                                            in.kind(),
                                            actor,
                                            field(in.body(), 2000),
                                            opinion ? in.consultationId() : null);
                            if (!owner) {
                                db.update(
                                        "update work_item set"
                                            + " status='DONE',closed_at=now(),row_version=row_version+1"
                                            + " where kind='CONSULT' and source_id=? and"
                                            + " status='OPEN'",
                                        row.get("consultationId"));
                                db.queryForList(
                                        "select deliver_work(w,?) from work_item w where"
                                                + " kind='CASE' and source_id=?",
                                        "OPINION_" + note,
                                        id);
                            }
                            yield note;
                        }
                        case "consultations" -> {
                            require(
                                    in.expiresAt() != null
                                            && in.expiresAt().isAfter(OffsetDateTime.now()),
                                    422,
                                    "INVALID_TIME");
                            var vet =
                                    one(
                                                    "select account_id from duty_candidate where"
                                                            + " farm_id=? and member_id=? and"
                                                            + " role='VET' and account_id<>?",
                                                    farm,
                                                    in.memberId(),
                                                    actor)
                                            .get("account_id");
                            require(
                                    db.queryForObject(
                                            "select not exists(select from active_consultation"
                                                    + " where case_id=? and invited_vet_id=?)",
                                            Boolean.class,
                                            id,
                                            vet),
                                    409,
                                    "ALREADY_INVITED");
                            UUID q =
                                    db.queryForObject(
                                            "insert into"
                                                + " consultation(farm_id,case_id,invited_vet_id,purpose,expires_at)"
                                                + " values(?,?,?,?,?) returning id",
                                            UUID.class,
                                            farm,
                                            id,
                                            vet,
                                            field(in.body(), 500),
                                            in.expiresAt());
                            require(
                                    db.update(
                                                    """
                                                    insert into consultation_grant(consultation_id,grant_id)
                                                    select ?,grant_id from consultation_candidate where farm_id=? and account_id=?
                                                    """,
                                                    q,
                                                    farm,
                                                    vet)
                                            > 0,
                                    409,
                                    "CHANGED");
                            db.update(
                                    "insert into"
                                        + " work_item(space,farm_id,kind,source_id,title,assignee,due_at)"
                                        + " values('FARM',?,'CONSULT',?,'病例会诊',?,?)",
                                    farm,
                                    q,
                                    vet,
                                    in.expiresAt());
                            yield q;
                        }
                        case "revoke" -> {
                            require(
                                    db.update(
                                                    "update consultation set"
                                                        + " revoked_at=clock_timestamp() where id=?"
                                                        + " and case_id=? and revoked_at is null",
                                                    in.consultationId(),
                                                    id)
                                            == 1,
                                    404,
                                    "NOT_FOUND");
                            db.update(
                                    "update work_item set"
                                        + " status='CANCELLED',closed_at=now(),row_version=row_version+1"
                                        + " where kind='CONSULT' and source_id=? and status='OPEN'",
                                    in.consultationId());
                            yield in.consultationId();
                        }
                        default -> throw new ApiError(400, "INVALID_REQUEST");
                    };
                });
    }

    private UUID draft(UUID farm, UUID id, UUID round, UUID actor, Input in) {
        require(
                in.dueAt() != null
                        && in.followUpDueAt() != null
                        && in.dueAt().isAfter(OffsetDateTime.now())
                        && in.followUpDueAt().isAfter(in.dueAt()),
                422,
                "INVALID_TIME");
        var source =
                one(
                        """
                        select h.pen_id,jsonb_build_object('house_name',h.house_name,'pen_name',h.pen_name,
                        'batch_code',h.batch_code,'head_count',h.head_count)::text as snapshot
                        from plan_positions(?,?) h join incident i on i.id=h.incident_id
                        where h.incident_id=? and h.pen_id=coalesce(?::uuid,i.pen_id) and h.location_version=?
                        """,
                        id,
                        actor,
                        in.incidentId(),
                        in.targetPenId(),
                        in.locationVersion());
        Object worker =
                in.memberId() == null
                        ? null
                        : one(
                                        "select account_id from duty_candidate where farm_id=? and"
                                                + " role='WORKER' and pen_id=? and member_id=?",
                                        farm,
                                        source.get("pen_id"),
                                        in.memberId())
                                .get("account_id");
        List<Step> additional = in.additionalTasks() == null ? List.of() : in.additionalTasks();
        require(additional.size() <= 19, 422, "TOO_MANY_TASKS");
        var workers = new ArrayList<Object>();
        for (var step : additional) {
            require(
                    step != null
                            && step.dueAt() != null
                            && step.dueAt().isAfter(OffsetDateTime.now())
                            && step.dueAt().isBefore(in.followUpDueAt()),
                    422,
                    "INVALID_TIME");
            field(step.body(), 2000);
            field(step.feedbackRequired(), 500);
            workers.add(
                    step.memberId() == null
                            ? null
                            : one(
                                            "select account_id from duty_candidate where farm_id=?"
                                                + " and role='WORKER' and pen_id=? and member_id=?",
                                            farm,
                                            source.get("pen_id"),
                                            step.memberId())
                                    .get("account_id"));
        }
        var confirmation =
                one("select id from current_confirmation where round_id=?", round).get("id");
        bump(id, access.version());
        int revision =
                db.queryForObject(
                        "select coalesce(max(revision),0)+1 from care_plan where case_id=?",
                        Integer.class,
                        id);
        db.update(
                "update care_plan set status='SUPERSEDED',row_version=row_version+1 where case_id=?"
                        + " and status='DRAFT'",
                id);
        UUID plan =
                db.queryForObject(
                        """
                        insert into care_plan(farm_id,case_id,round_id,revision,incident_id,location_version,confirmation_id,content,feedback_required,worker_id,due_at,follow_up_due_at,change_reason,target_pen_id,target_snapshot)
                        values(?,?,?,?,?,?,?,?,?,?,?,?,?,?,?::jsonb) returning id
                        """,
                        UUID.class,
                        farm,
                        id,
                        round,
                        revision,
                        in.incidentId(),
                        in.locationVersion(),
                        confirmation,
                        field(in.body(), 2000),
                        field(in.feedbackRequired(), 500),
                        worker,
                        in.dueAt(),
                        in.followUpDueAt(),
                        revision > 1 ? field(in.reason(), 240) : null,
                        source.get("pen_id"),
                        source.get("snapshot"));
        db.update(
                "insert into plan_step select"
                        + " farm_id,id,1,content,feedback_required,worker_id,due_at from care_plan"
                        + " where id=?",
                plan);
        int ordinal = 1;
        for (var step : additional) {
            Object executor = workers.get(ordinal - 1);
            db.update(
                    "insert into"
                        + " plan_step(farm_id,plan_id,ordinal,content,feedback_required,worker_id,due_at)"
                        + " values(?,?,?,?,?,?,?)",
                    farm,
                    plan,
                    ++ordinal,
                    field(step.body(), 2000),
                    field(step.feedbackRequired(), 500),
                    executor,
                    step.dueAt());
        }
        return plan;
    }

    public UUID transition(UUID farm, UUID plan, String action, Input in) {
        var s = access.farm(farm, true);
        var actor = s.user().id();
        return access.command(
                s.user(),
                farm,
                in,
                action.equals("pause") || action.equals("resume") || action.equals("discard")
                        ? field(in.reason(), 240)
                        : null,
                () -> {
                    var p =
                            one(
                                    """
                                    select p.*,coalesce(p.target_pen_id,i.pen_id) pen_id,k.case_no from care_plan p join open_clinical_case k on k.id=p.case_id and k.current_round_id=p.round_id
                                    join incident i on i.id=p.incident_id where p.farm_id=? and p.id=? and k.owner_vet_id=? for update of p
                                    """,
                                    farm,
                                    plan,
                                    actor);
                    UUID id = (UUID) p.get("case_id");
                    require(
                            (long) p.get("row_version") == access.version(),
                            412,
                            "VERSION_MISMATCH");
                    bump(id, in.caseVersion());
                    if (action.equals("discard")) {
                        field(in.reason(), 240);
                        require(
                                db.update(
                                                "update care_plan set"
                                                    + " status='SUPERSEDED',row_version=row_version+1"
                                                    + " where id=? and status='DRAFT'",
                                                plan)
                                        == 1,
                                409,
                                "INVALID_TRANSITION");
                        return plan;
                    }
                    boolean pause = action.equals("pause"), resume = action.equals("resume");
                    if (!pause) access.requireWeb(s.user());
                    require(
                            (pause ? "ACTIVE" : resume ? "PAUSED" : "DRAFT")
                                    .equals(p.get("status")),
                            409,
                            "INVALID_TRANSITION");
                    if (!pause) {
                        require(
                                db.queryForObject(
"""
                                        select exists(select from care_plan p join case_incident l on l.case_id=p.case_id and l.incident_id=p.incident_id and l.ended_at is null
                                        join incident i on i.id=l.incident_id join health_position h on h.farm_id=p.farm_id and h.batch_id=i.batch_id and h.pen_id=coalesce(p.target_pen_id,i.pen_id)
                                        where p.id=? and exists(select from duty_candidate v where v.farm_id=p.farm_id and v.role='VET' and v.account_id=? and v.pen_id=h.pen_id) and p.location_version=h.location_version
                                        and p.confirmation_id=(select id from current_confirmation where round_id=p.round_id)
                                        and exists(select from plan_step s where s.plan_id=p.id)
and not exists(select from plan_step s left join care_task_scope t on t.plan_id=s.plan_id and t.ordinal=s.ordinal
where s.plan_id=p.id and (t.id is null or t.status not in ('DONE','CANCELLED')) and
(s.due_at<=clock_timestamp() or (coalesce(t.assignee,s.worker_id) is not null and not exists(
select from duty_candidate c where c.farm_id=p.farm_id and c.role='WORKER' and c.account_id=coalesce(t.assignee,s.worker_id) and c.pen_id=h.pen_id)))))

""",
                                        Boolean.class,
                                        plan,
                                        actor),
                                409,
                                "RECHECK_PLAN");
                    }
                    if (pause || resume) {
                        db.update(
                                "update care_plan set status=?,row_version=row_version+1 where"
                                        + " id=?",
                                pause ? "PAUSED" : "ACTIVE",
                                plan);
                        if (pause) stop(plan, false);
                        else {
                            db.update(
                                    "update execution_task set status='PENDING' where plan_id=? and"
                                            + " status='PAUSED'",
                                    plan);
                            db.update(
                                    """
                                    update work_item set status='OPEN',closed_at=null,round_no=round_no+1,row_version=row_version+1
                                    where kind='EXECUTION' and source_id in(select id from execution_task where plan_id=? and status='PENDING')
                                    """,
                                    plan);
                        }
                    } else {
                        var current =
                                db.queryForList(
                                        "select id from care_plan where case_id=? and status in"
                                                + " ('ACTIVE','PAUSED')",
                                        UUID.class,
                                        id);
                        require(
                                current.isEmpty() == action.equals("sign"),
                                409,
                                "INVALID_TRANSITION");
                        if (!current.isEmpty()) {
                            var previous = current.getFirst();
                            stop(previous, true);
                            db.update(
                                    "update care_plan set"
                                            + " status='SUPERSEDED',row_version=row_version+1 where"
                                            + " id=?",
                                    previous);
                        }
                        db.update(
                                "update care_plan set"
                                    + " status='ACTIVE',signed_at=clock_timestamp(),signed_by=?,row_version=row_version+1"
                                    + " where id=?",
                                actor,
                                plan);
                        db.update(
"""
with tasks as (
 insert into execution_task(farm_id,plan_id,ordinal,status)
 select farm_id,plan_id,ordinal,'PENDING' from plan_step where plan_id=? order by ordinal
 returning id,plan_id,ordinal)
insert into work_item(space,farm_id,kind,source_id,title,assignee,queue,role,pen_id,due_at)
select 'FARM',s.farm_id,'EXECUTION',t.id,?||' · '||t.ordinal,s.worker_id,
case when s.worker_id is null then 'MANAGER' end,'WORKER',?,s.due_at from tasks t
join plan_step s on s.plan_id=t.plan_id and s.ordinal=t.ordinal
""",
                                plan,
                                "方案执行 · " + p.get("case_no") + " V" + p.get("revision"),
                                p.get("pen_id"));
                    }
                    db.update(
                            "update work_item set"
                                + " title=?,due_at=?,round_no=round_no+1,row_version=row_version+1"
                                + " where kind='CASE' and source_id=?",
                            (pause ? "方案暂停 · " : "病例复查 · ") + p.get("case_no"),
                            p.get("follow_up_due_at"),
                            id);
                    return plan;
                });
    }

    private void stop(UUID plan, boolean replace) {
        db.update(
                "update execution_task set status=case when ? and status='PENDING' then 'CANCELLED'"
                        + " else 'PAUSED' end where plan_id=? and status in"
                        + " ('PENDING','STARTED','BLOCKED')",
                replace,
                plan);
        db.update(
                """
                update work_item set status='CANCELLED',closed_at=now(),row_version=row_version+1
                where kind='EXECUTION' and status='OPEN' and source_id in(select id from execution_task where plan_id=?)
                """,
                plan);
    }
}
