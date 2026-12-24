package com.linyi.pighealth.farm;

import static com.linyi.pighealth.system.ApiError.*;

import com.linyi.pighealth.system.Access;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

@Service
@Transactional
public class AnimalService {
    record Registration(String earTag, UUID batchId, UUID penId, long locationVersion) {}

    record Link(UUID caseId, UUID incidentId) {}

    private final JdbcTemplate db;
    private final Access access;

    AnimalService(Access access, JdbcTemplate db) {
        this.access = access;
        this.db = db;
    }

    private static final String CANDIDATES =
            """
            from open_clinical_case k join case_incident l on l.case_id=k.id and l.ended_at is null
            join incident i on i.id=l.incident_id
            join animal_assignment q on q.farm_id=k.farm_id and q.pen_id=i.pen_id and q.batch_id=i.batch_id
            and q.from_at<=i.occurred_at and (q.to_at is null or q.to_at>i.occurred_at)
            where k.farm_id=? and k.owner_vet_id=? and q.animal_id=? and exists(select 1 from animal_assignment curr join duty_candidate dc on dc.pen_id=curr.pen_id and dc.role='VET' and dc.account_id=k.owner_vet_id where curr.animal_id=q.animal_id and curr.to_at is null)
            """;

    public Object read(UUID farm, UUID id) {
        var scope = access.farm(farm, false);
        var actor = scope.user().id();
        var list =
                db.queryForList(
                        """
                        select h.id,h.ear_tag as "earTag",h.status,h.row_version as "rowVersion",h.batch_id as "batchId",
                        h.pen_id as "penId",h.batch,h.house,h.pen,h.from_at as "fromAt",h.to_at as "toAt"
                        from animal_history h
                        where h.farm_id=? and (?::uuid is null or h.id=?) and (h.to_at is null or
                        (h.status='EXITED' and h.to_at=(select max(q.to_at) from animal_assignment q where q.animal_id=h.id)))
                        and (? or exists(select 1 from duty_candidate c where c.account_id=? and c.pen_id=h.pen_id))
                        order by h.ear_tag
                        """,
                        farm,
                        id,
                        id,
                        scope.manager(),
                        actor);
        if (id == null) return list;
        require(!list.isEmpty(), 404, "NOT_FOUND");
        var row = list.getFirst();
        row.put(
                "history",
                db.queryForList(
                        """
                        select h.batch,h.house,h.pen,h.from_at as "fromAt",h.to_at as "toAt",
                        h.inbound_id as "inboundId",h.outbound_id as "outboundId"
                        from animal_history h where h.farm_id=? and h.id=? and
                        (? or exists(select 1 from duty_candidate c where c.account_id=? and c.pen_id=h.pen_id))
                        order by h.from_at desc
                        """,
                        farm,
                        id,
                        scope.manager(),
                        actor));
        row.put(
                "cases",
                db.queryForList(
                        """
                        select k.case_no as "caseNo",p.phase,i.occurred_at as "occurredAt",
                        case when k.owner_vet_id=? and exists(select 1 from accessible_case v where v.id=k.id) then k.id end as "caseId"
                        from animal_case a join clinical_case k on k.id=a.case_id join case_phase p on p.id=k.id
                        join incident i on i.id=a.incident_id where a.farm_id=? and a.animal_id=?
                        and (? or exists(select 1 from duty_candidate c where c.pen_id=i.pen_id and c.role='VET' and c.account_id=?))
                        order by i.occurred_at desc
                        """,
                        actor,
                        farm,
                        id,
                        scope.manager(),
                        actor));
        if ("ACTIVE".equals(row.get("status")))
            row.put(
                    "candidates",
                    db.queryForList(
                            """
                            select k.case_no as "caseNo",k.id as "caseId",i.id as "incidentId",i.occurred_at as "occurredAt"
                            """
                                    + CANDIDATES
                                    + """
                                    and not exists(select 1 from animal_case a where a.animal_id=q.animal_id and a.incident_id=i.id and a.case_id=k.id)
                                    order by i.occurred_at desc
                                    """,
                            farm,
                            actor,
                            id));
        return row;
    }

    public UUID register(UUID farm, Registration input) {
        var s = access.farm(farm, true);
        s.manage();
        access.requireWeb(s.user());
        return access.command(
                s.user(),
                farm,
                input,
                null,
                () -> {
                    String tag = field(input.earTag(), 60);
                    require(
                            tag.codePoints().noneMatch(Character::isISOControl),
                            422,
                            "INVALID_ANIMALS");
                    require(
                            !db.queryForList(
                                            """
                                            select 1 from health_position p where p.farm_id=? and p.batch_id=? and p.pen_id=? and p.location_version=?
                                            and p.head_count>(select count(*) from animal_assignment q where q.farm_id=p.farm_id and q.batch_id=p.batch_id and q.pen_id=p.pen_id and q.to_at is null)
                                            """,
                                            farm,
                                            input.batchId(),
                                            input.penId(),
                                            input.locationVersion())
                                    .isEmpty(),
                            409,
                            "TAG_CAPACITY");
                    var ids =
                            db.queryForList(
                                    "insert into animal(farm_id,ear_tag) values(?,?) on conflict do"
                                            + " nothing returning id",
                                    UUID.class,
                                    farm,
                                    tag);
                    require(!ids.isEmpty(), 409, "TAG_EXISTS");
                    UUID id = ids.getFirst();
                    db.update(
                            "insert into animal_assignment(farm_id,animal_id,batch_id,pen_id)"
                                    + " values(?,?,?,?)",
                            farm,
                            id,
                            input.batchId(),
                            input.penId());
                    return id;
                });
    }

    public UUID link(UUID farm, UUID id, Link input) {
        var u = access.farm(farm, true).user();
        access.requireWeb(u);
        return access.command(
                u,
                farm,
                input,
                null,
                () -> {
                    require(
                            !db.queryForList(
                                            "select 1 from animal_history h join duty_candidate c"
                                                + " on c.pen_id=h.pen_id where h.farm_id=? and"
                                                + " h.id=? and h.to_at is null and c.role='VET' and"
                                                + " c.account_id=?",
                                            farm,
                                            id,
                                            u.id())
                                    .isEmpty(),
                            404,
                            "NOT_FOUND");
                    var matches =
                            db.queryForList(
                                    "select q.id " + CANDIDATES + " and k.id=? and i.id=?",
                                    UUID.class,
                                    farm,
                                    u.id(),
                                    id,
                                    input.caseId(),
                                    input.incidentId());
                    require(matches.size() == 1, 404, "NOT_FOUND");
                    require(
                            !db.queryForList(
                                            "select 1 from animal where id=? and row_version=?",
                                            id,
                                            access.version())
                                    .isEmpty(),
                            412,
                            "VERSION_MISMATCH");
                    var links =
                            db.queryForList(
                                    """
                                    insert into animal_case(farm_id,animal_id,assignment_id,case_id,incident_id,linked_by)
                                    values(?,?,?,?,?,?) on conflict do nothing returning id
                                    """,
                                    UUID.class,
                                    farm,
                                    id,
                                    matches.getFirst(),
                                    input.caseId(),
                                    input.incidentId(),
                                    u.id());
                    require(!links.isEmpty(), 409, "ANIMAL_LINKED");
                    db.update("update animal set row_version=row_version+1 where id=?", id);
                    return links.getFirst();
                });
    }
}
