package com.linyi.pighealth.farm;

import static com.linyi.pighealth.system.ApiError.*;

import com.linyi.pighealth.system.Access;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

@Service
@Transactional
class StockReviews {
    private final JdbcTemplate db;
    private final Access access;

    StockReviews(JdbcTemplate db, Access access) {
        this.db = db;
        this.access = access;
    }

    record Decision(String status, String snapshot, String reason) {}

    private Access.Scope manager(UUID farm, boolean write) {
        var s = access.farm(farm, write);
        s.manage();
        access.requireWeb(s.user());
        return s;
    }

    public Object list(UUID farm) {
        manager(farm, false);
        return db.queryForList(
                """
                select r.id,r.event_id as "eventId",r.effective_count as "effectiveCount",r.proposed_count as "proposedCount",
                r.reason,r.status,r.row_version as "rowVersion",r.requested_at as "requestedAt",a.login_norm as login,
                r.resolution,r.resolved_at as "resolvedAt",z.login_norm as resolver,r.initial_snapshot::text as initial,
                coalesce(r.final_snapshot,stock_review_snapshot(r.farm_id,r.event_id))::text as snapshot
                from stock_review r join account a on a.id=r.requested_by left join account z on z.id=r.resolved_by
                where r.farm_id=? order by (r.status='OPEN') desc,r.requested_at desc
                """,
                farm);
    }

    public UUID request(UUID farm, UUID event, FarmService.Correction body) {
        var s = manager(farm, true);
        long expected = access.version();
        String reason = field(body.reason(), 240);
        require(body.count() != null && body.count() >= 0, 422, "INVALID_MOVEMENT");
        return access.command(
                s.user(),
                farm,
                List.of(event, expected, body.count()),
                reason,
                () -> {
                    var rows =
                            db.queryForList(
                                    """
                                    select m.version,m.effective_count,h.archived_at,
                                    stock_conflict(m.id,m.batch_id,m.pen_id,m.happened_at,b.location_version) as conflict
                                    from stock_movement m join batch_balance b using(farm_id,batch_id,pen_id)
                                    join herd_batch h on h.id=m.batch_id where m.farm_id=? and m.id=? and m.corrects_id is null
                                    """,
                                    farm,
                                    event);
                    require(!rows.isEmpty(), 404, "NOT_FOUND");
                    var first = rows.getFirst();
                    require((long) first.get("version") == expected, 412, "VERSION_MISMATCH");
                    int previous = (int) first.get("effective_count");
                    require(
                            previous > 0 && previous != body.count(),
                            409,
                            "STOCK_ALREADY_CORRECTED");
                    require(
                            rows.stream().noneMatch(r -> r.get("archived_at") != null)
                                    && rows.stream().anyMatch(r -> (boolean) r.get("conflict")),
                            409,
                            "REVIEW_NOT_APPLICABLE");
                    var id =
                            db.query(
                                    """
                                    insert into stock_review(farm_id,event_id,requested_by,effective_count,proposed_count,reason,initial_snapshot)
                                    values(?,?,?,?,?,?,stock_review_snapshot(?,?)) on conflict do nothing returning id
                                    """,
                                    rs -> rs.next() ? rs.getObject(1, UUID.class) : null,
                                    farm,
                                    event,
                                    s.user().id(),
                                    previous,
                                    body.count(),
                                    reason,
                                    farm,
                                    event);
                    require(id != null, 409, "REVIEW_PENDING");
                    db.update(
                            """
                            insert into work_item(space,farm_id,kind,source_id,title,queue,due_at)
                            values('FARM',?,'STOCK_REVIEW',?,'存栏流水 · 历史更正核查','MANAGER',now()+interval '1 day')
                            """,
                            farm,
                            id);
                    return id;
                });
    }

    public UUID resolve(UUID farm, UUID id, Decision body) {
        var s = manager(farm, true);
        long expected = access.version();
        String reason = field(body.reason(), 240);
        require(
                "VERIFIED".equals(body.status()) || "DISMISSED".equals(body.status()),
                422,
                "DOMAIN_VALIDATION");
        require(body.snapshot() != null, 422, "DOMAIN_VALIDATION");
        return access.command(
                s.user(),
                farm,
                List.of(id, expected, body.status(), body.snapshot()),
                reason,
                () -> {
                    var rows =
                            db.queryForList(
                                    """
                                    select status,row_version,stock_review_snapshot(farm_id,event_id)::text as snapshot
                                    from stock_review where farm_id=? and id=? for update
                                    """,
                                    farm,
                                    id);
                    require(!rows.isEmpty(), 404, "NOT_FOUND");
                    var r = rows.getFirst();
                    require(
                            (long) r.get("row_version") == expected
                                    && "OPEN".equals(r.get("status"))
                                    && body.snapshot().equals(r.get("snapshot")),
                            412,
                            "VERSION_MISMATCH");
                    db.update(
                            """
                            update stock_review set status=?,resolved_at=clock_timestamp(),resolved_by=?,resolution=?,final_snapshot=?::jsonb,
                            row_version=row_version+1 where id=? and farm_id=?
                            """,
                            body.status(),
                            s.user().id(),
                            reason,
                            body.snapshot(),
                            id,
                            farm);
                    require(
                            db.update(
                                            """
                                            update work_item set status='DONE',closed_at=now(),resolution=?,row_version=row_version+1
                                            where kind='STOCK_REVIEW' and farm_id=? and source_id=? and status='OPEN'
                                            """,
                                            reason,
                                            farm,
                                            id)
                                    == 1,
                            409,
                            "TASK_STATE");
                    return id;
                });
    }
}
