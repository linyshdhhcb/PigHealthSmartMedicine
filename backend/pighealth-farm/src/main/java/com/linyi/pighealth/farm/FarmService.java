package com.linyi.pighealth.farm;

import static com.linyi.pighealth.system.ApiError.*;

import com.linyi.pighealth.system.*;
import com.linyi.pighealth.system.Access.Scope;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.*;

@Service
@Transactional
public class FarmService {
    record Site(String code, String name, UUID houseId) {}

    record Position(UUID batchId, UUID penId, long version) {}

    record Movement(
            Position source, Position target, int count, String reason, List<UUID> animalIds) {
        // Preserve the digest of untagged commands submitted before individual files were
        // introduced.
        Object receiptInput() {
            return animalIds == null || animalIds.isEmpty()
                    ? "Movement[source="
                            + source
                            + ", target="
                            + target
                            + ", count="
                            + count
                            + ", reason="
                            + reason
                            + "]"
                    : this;
        }
    }

    private final JdbcTemplate db;
    private final Access access;

    FarmService(JdbcTemplate db, Access access) {
        this.db = db;
        this.access = access;
    }

    // Resolve both levels on the server. An empty assignment never means the entire site.
    public Object directory(UUID farm) {
        Scope scope = access.farm(farm, false);
        var houses =
                db.queryForList(
                        """
                        select id,code,name,enabled,row_version as "rowVersion" from house where farm_id=? order by code
                        """,
                        farm);
        var pens =
                db.queryForList(
                        """
                        select p.id,p.code,p.name,p.enabled,p.house_id as "houseId",h.name as house,
                        p.row_version as "rowVersion" from pen p join house h on h.id=p.house_id
                        where p.farm_id=? order by h.code,p.code
                        """,
                        farm);
        var balances =
                db.queryForList(
                        """
                        select b.batch_id as "batchId",b.pen_id as "penId",b.head_count as count,
                        b.location_version as version,h.code,p.name as pen from batch_balance b
                        join herd_batch h on h.id=b.batch_id join pen p on p.id=b.pen_id
                        where b.farm_id=? and h.archived_at is null order by h.code,p.code
                        """,
                        farm);
        var batches =
                db.queryForList(
                        """
                        select id,code,opened_at as "openedAt",archived_at is not null as archived,
                        row_version as "rowVersion" from herd_batch where farm_id=? order by opened_at desc
                        """,
                        farm);
        if (!scope.manager()) {
            Set<Object> visibleHouses = new HashSet<>(),
                    visiblePens = new HashSet<>(),
                    visibleBatches = new HashSet<>();
            for (var grant : scope.bindings()) {
                if (grant.houseId() != null) visibleHouses.add(grant.houseId());
                if (grant.penId() != null) visiblePens.add(grant.penId());
            }
            for (var p : pens)
                if (visibleHouses.contains(p.get("houseId"))) visiblePens.add(p.get("id"));
            pens.removeIf(p -> !visiblePens.contains(p.get("id")));
            for (var p : pens) visibleHouses.add(p.get("houseId"));
            houses.removeIf(h -> !visibleHouses.contains(h.get("id")));
            balances.removeIf(
                    b -> !visiblePens.contains(b.get("penId")) || (int) b.get("count") == 0);
            for (var b : balances) visibleBatches.add(b.get("batchId"));
            batches.removeIf(b -> !visibleBatches.contains(b.get("id")));
        }
        return Map.of("houses", houses, "pens", pens, "batches", batches, "balances", balances);
    }

    public Object locations(UUID farm, UUID batch, OffsetDateTime at, UUID cursor, int limit) {
        access.farm(farm, false).manage();
        require(
                limit > 0
                        && limit <= 100
                        && (at == null || (cursor == null && !at.isAfter(OffsetDateTime.now()))),
                400,
                "INVALID_REQUEST");
        require(
                !db.queryForList("select id from herd_batch where farm_id=? and id=?", farm, batch)
                        .isEmpty(),
                404,
                "NOT_FOUND");
        var args = new ArrayList<Object>(List.of(farm, batch));
        String filter = "";
        if (at != null) {
            filter = " and i.from_at<=? and (i.to_at is null or i.to_at>?)";
            args.add(at);
            args.add(at);
        } else if (cursor != null) {
            var times =
                    db.queryForList(
                            """
                            select e.happened_at from stock_event e join stock_entry l on e.id=l.event_id
                            where l.farm_id=? and l.batch_id=? and e.id=?
                            """,
                            OffsetDateTime.class,
                            farm,
                            batch,
                            cursor);
            require(!times.isEmpty(), 400, "INVALID_CURSOR");
            filter = " and (i.from_at,i.event_id)<(?,?)";
            args.add(times.getFirst());
            args.add(cursor);
        }
        // Rank whole events so transfers never straddle page boundaries.
        String source = at == null ? "stock_interval" : "batch_location";
        if (at == null) args.add(limit + 1);
        var items =
                db.queryForList(
                        """
                        with matches as (
                            select i.*,dense_rank() over(order by i.from_at desc,i.event_id desc) as seq
                            from %s i where i.farm_id=? and i.batch_id=? %s
                        )
                        select m.event_id as "eventId",m.pen_id as "penId",p.name as pen,h.name as house,
                        e.type,e.corrects_id as "correctsId",m.delta,m.resulting_count as count,
                        to_char(m.from_at at time zone 'UTC','YYYY-MM-DD"T"HH24:MI:SS.US"Z"') as "fromAt",
                        to_char(m.to_at at time zone 'UTC','YYYY-MM-DD"T"HH24:MI:SS.US"Z"') as "toAt",
                        m.next_event_id as "nextEventId",peer.code as "peerBatch",other.name as "peerPen",m.seq
                        from matches m join stock_event e on e.id=m.event_id join pen p on p.id=m.pen_id join house h on h.id=p.house_id
                        left join stock_entry x on x.farm_id=m.farm_id and x.event_id=m.event_id
                            and (x.batch_id,x.pen_id)<>(m.batch_id,m.pen_id)
                        left join herd_batch peer on peer.id=x.batch_id left join pen other on other.id=x.pen_id
                        %s order by m.seq,m.delta,m.pen_id
                        """
                                .formatted(source, filter, at == null ? "where m.seq<=?" : ""),
                        args.toArray());
        var result = new LinkedHashMap<String, Object>();
        boolean more = at == null && items.removeIf(row -> (long) row.get("seq") > limit);
        items.forEach(row -> row.remove("seq"));
        result.put("items", items);
        result.put("nextCursor", more ? items.getLast().get("eventId") : null);
        return result;
    }

    public Object ledger(UUID farm) {
        access.farm(farm, false).manage();
        return db.queryForList(
                """
                               select e.id,e.type,e.happened_at as "happenedAt",e.reason,h.code,p.name as pen,
                               l.delta,l.resulting_count as balance,l.corrects_id as "correctsId",l.version as "rowVersion",
                               case when l.corrects_id is null then l.effective_count else l.corrected_count end as "effectiveCount",
                               (select string_agg(b.code||' / '||n.name, ' → ' order by x.delta) from stock_entry x join herd_batch b on b.id=x.batch_id join pen n on n.id=x.pen_id where x.event_id=e.id) as movement,
                (select string_agg(a.ear_tag,', ' order by a.ear_tag) from animal_assignment q join animal a on a.id=q.animal_id
                where (l.delta<0 and q.outbound_id=e.id) or (l.delta>0 and q.inbound_id=e.id)) as "earTags"
                from stock_movement l join stock_event e on e.id=l.id
                               join herd_batch h on h.id=l.batch_id join pen p on p.id=l.pen_id
                               where l.farm_id=? order by e.happened_at desc,e.id,l.delta limit 200
                """,
                farm);
    }

    private void parent(UUID farm, UUID id) {
        require(
                !db.queryForList(
                                "select id from house where farm_id=? and id=? and enabled",
                                farm,
                                id)
                        .isEmpty(),
                404,
                "NOT_FOUND");
    }

    public UUID create(UUID farm, String kind, Site input) {
        var scope = access.farm(farm, true);
        scope.manage();
        return access.command(
                scope.user(),
                farm,
                input,
                null,
                () -> {
                    String code = code(input.code());
                    if (kind.equals("batches"))
                        return db.queryForObject(
                                "insert into herd_batch(farm_id,code) values(?,?) returning id",
                                UUID.class,
                                farm,
                                code);
                    String name = field(input.name(), 80);
                    if (kind.equals("houses"))
                        return db.queryForObject(
                                "insert into house(farm_id,code,name) values(?,?,?) returning id",
                                UUID.class,
                                farm,
                                code,
                                name);
                    parent(farm, input.houseId());
                    return db.queryForObject(
                            "insert into pen(farm_id,house_id,code,name) values(?,?,?,?) returning"
                                    + " id",
                            UUID.class,
                            farm,
                            input.houseId(),
                            code,
                            name);
                });
    }

    public List<Map<String, Object>> blockers(UUID farm, UUID id) {
        access.farm(farm, false).manage();
        require(
                !db.queryForList("select id from herd_batch where farm_id=? and id=?", farm, id)
                        .isEmpty(),
                404,
                "NOT_FOUND");
        return pending(farm, id);
    }

    private List<Map<String, Object>> pending(UUID farm, UUID id) {
        return db.queryForList(
                """
                with batch as (select id,farm_id from herd_batch where farm_id=? and id=?),
                plans as (select p.* from inspection_plan p join batch b on p.batch_id=b.id and p.farm_id=b.farm_id),
                reports as (select i.* from incident i join batch b on i.batch_id=b.id and i.farm_id=b.farm_id),
                items(kind,id,owner,queue) as (
                    select 'STOCK',z.pen_id,null::uuid,'MANAGER' from batch_balance z
                        join batch b on z.batch_id=b.id and z.farm_id=b.farm_id where z.head_count>0
                    union all
                    select 'STOCK_REVIEW',r.id,null,'MANAGER' from stock_review r join stock_entry l on r.event_id=l.event_id
                    join batch b on b.id=l.batch_id and b.farm_id=r.farm_id where r.status='OPEN'
                union all
                select 'PLAN',p.id,m.account_id,null from plans p join membership m on m.id=p.member_id
                        where p.status='ACTIVE'
                    union all
                    select 'TASK',t.id,w.assignee,w.queue from inspection_task t join plans p on p.id=t.plan_id
                        left join work_item w on w.source_id=t.id and w.kind='INSPECTION' and w.status='OPEN'
                        where t.status in ('PENDING','STARTED','MOVED')
                    union all
                    select 'INCIDENT',i.id,w.assignee,coalesce(w.queue,'VET') from reports i
                        left join work_item w on w.source_id=i.id and w.kind in ('INCIDENT','INFO') and w.status='OPEN'
                        where i.status in ('WAITING','IN_TRIAGE','NEEDS_INFO','REVIEW')
                    union all
                    select distinct 'CASE',k.id,k.owner_vet_id,null from reports i join case_incident l on l.incident_id=i.id
                        join clinical_case k on k.id=l.case_id join case_phase c on c.id=k.id
                        where l.ended_at is null and c.phase<>'CLOSED'
                    union all
                    select 'RX',r.id,r.author_id,null from prescription r join reports i on r.incident_id=i.id
                        where r.status in ('DRAFT','PENDING','ACTIVE','PAUSED')
                    union all
                    select 'PREVENTION',p.id,p.owner_vet_id,null from prevention_plan p
                        join batch b on p.batch_id=b.id and p.farm_id=b.farm_id where p.status in ('DRAFT','CONFIRMED')
                )
                select i.kind,i.id,a.login_norm as login,i.queue from items i left join account a on a.id=i.owner
                order by i.kind,i.id
                """,
                farm,
                id);
    }

    public UUID state(UUID farm, String kind, UUID id, String action, String reason) {
        var scope = access.farm(farm, true);
        scope.manage();
        return access.command(
                scope.user(),
                farm,
                reason,
                field(reason, 240),
                () -> {
                    boolean archive = action.equals("archive"), enable = action.equals("enable");
                    require(archive == kind.equals("batches"), 422, "DOMAIN_VALIDATION");
                    String table =
                            switch (kind) {
                                case "houses" -> "house";
                                case "pens" -> "pen";
                                default -> "herd_batch";
                            };
                    require(
                            !db.queryForList(
                                            "select id from " + table + " where farm_id=? and id=?",
                                            farm,
                                            id)
                                    .isEmpty(),
                            404,
                            "NOT_FOUND");
                    if (archive) {
                        require(
                                db.queryForList(
                                                "select 1 from batch_balance where farm_id=? and"
                                                        + " batch_id=? and head_count>0",
                                                farm,
                                                id)
                                        .isEmpty(),
                                409,
                                "STOCK_REMAINS");
                        require(pending(farm, id).isEmpty(), 409, "BATCH_PENDING");
                        db.update(
                                "update inspection_plan set"
                                    + " status='FINISHED',row_version=row_version+1 where farm_id=?"
                                    + " and batch_id=? and status='PAUSED'",
                                farm,
                                id);
                        require(
                                db.update(
                                                """
                                                update herd_batch set archived_at=now(),row_version=row_version+1
                                                where id=? and row_version=? and archived_at is null
                                                """,
                                                id,
                                                access.version())
                                        == 1,
                                412,
                                "VERSION_MISMATCH");
                    } else {
                        if (!enable && table.equals("house"))
                            require(
                                    db.queryForList(
                                                    "select 1 from pen where house_id=? and"
                                                            + " enabled",
                                                    id)
                                            .isEmpty(),
                                    409,
                                    "ACTIVE_PENS");
                        if (!enable && table.equals("pen"))
                            require(
                                    db.queryForList(
                                                    "select 1 from batch_balance where pen_id=? and"
                                                            + " head_count>0",
                                                    id)
                                            .isEmpty(),
                                    409,
                                    "STOCK_REMAINS");
                        if (enable && table.equals("pen"))
                            parent(
                                    farm,
                                    db.queryForObject(
                                            "select house_id from pen where id=?", UUID.class, id));
                        require(
                                db.update(
                                                "update "
                                                        + table
                                                        + " set enabled=?,"
                                                        + " row_version=row_version+1 where id=?"
                                                        + " and enabled<>? and row_version=?",
                                                enable,
                                                id,
                                                enable,
                                                access.version())
                                        == 1,
                                412,
                                "VERSION_MISMATCH");
                    }
                    return id;
                });
    }

    // The farm row serializes mutations, including changes to grants, pens and balances.
    public UUID move(UUID farm, Movement body) {
        Scope scope = access.farm(farm, true);
        scope.manage();
        return access.command(
                scope.user(),
                farm,
                body.receiptInput(),
                field(body.reason(), 240),
                () -> {
                    Position from = body.source(), to = body.target();
                    require(
                            body.count() > 0 && (from != null || to != null),
                            422,
                            "INVALID_MOVEMENT");
                    if (from != null && to != null)
                        require(
                                !Objects.equals(from.penId(), to.penId())
                                        || !Objects.equals(from.batchId(), to.batchId()),
                                422,
                                "INVALID_MOVEMENT");
                    List<UUID> animals = body.animalIds() == null ? List.of() : body.animalIds();
                    require(
                            animals.size() <= body.count()
                                    && animals.stream().noneMatch(Objects::isNull)
                                    && new HashSet<>(animals).size() == animals.size()
                                    && (from != null || animals.isEmpty()),
                            422,
                            "INVALID_ANIMALS");
                    if (from != null) {
                        var registered =
                                db.queryForList(
                                        "select animal_id from animal_assignment where farm_id=?"
                                                + " and batch_id=? and pen_id=? and to_at is null",
                                        UUID.class,
                                        farm,
                                        from.batchId(),
                                        from.penId());
                        require(
                                new HashSet<>(registered).containsAll(animals),
                                409,
                                "ANIMAL_MOVED");
                        var counts =
                                db.queryForList(
                                        "select head_count from batch_balance where farm_id=? and"
                                                + " batch_id=? and pen_id=? and location_version=?",
                                        Integer.class,
                                        farm,
                                        from.batchId(),
                                        from.penId(),
                                        from.version());
                        if (!registered.isEmpty() && !counts.isEmpty())
                            require(
                                    counts.getFirst() - body.count()
                                            >= registered.size() - animals.size(),
                                    409,
                                    "TAGGED_REMAIN");
                    }
                    String type =
                            from == null
                                    ? "IN"
                                    : to == null
                                            ? "OUT"
                                            : from.batchId() != null
                                                            && from.batchId().equals(to.batchId())
                                                    ? "TRANSFER"
                                                    : "REGROUP";
                    UUID event =
                            db.queryForObject(
                                    """
                                    insert into stock_event(farm_id,actor,type,reason,happened_at) values(?,?,?,?,clock_timestamp()) returning id
                                    """,
                                    UUID.class,
                                    farm,
                                    scope.user().id(),
                                    type,
                                    body.reason());
                    if (from != null) entry(farm, event, from, -body.count());
                    if (to != null) entry(farm, event, to, body.count());
                    for (UUID animal : animals) {
                        require(
                                db.update(
                                                """
                                                update animal_assignment q set to_at=e.happened_at,outbound_id=e.id from stock_event e
                                                where e.id=? and q.animal_id=? and q.farm_id=? and q.batch_id=? and q.pen_id=? and q.to_at is null
                                                """,
                                                event,
                                                animal,
                                                farm,
                                                from.batchId(),
                                                from.penId())
                                        == 1,
                                409,
                                "ANIMAL_MOVED");
                        if (to != null)
                            db.update(
                                    """
                                    insert into animal_assignment(farm_id,animal_id,batch_id,pen_id,from_at,inbound_id)
                                    select farm_id,?,?,?,happened_at,id from stock_event where id=?
                                    """,
                                    animal,
                                    to.batchId(),
                                    to.penId(),
                                    event);
                        db.update(
                                "update animal set row_version=row_version+1,status=? where id=?"
                                        + " and farm_id=?",
                                to == null ? "EXITED" : "ACTIVE",
                                animal,
                                farm);
                    }
                    return event;
                });
    }

    record Correction(Integer count, String reason) {}

    public UUID correct(UUID farm, UUID original, Correction input) {
        var scope = access.farm(farm, true);
        scope.manage();
        access.requireWeb(scope.user());
        long expected = access.version();
        String reason = field(input.reason(), 240);
        require(input.count() != null && input.count() >= 0, 422, "INVALID_MOVEMENT");
        return access.command(
                scope.user(),
                farm,
                List.of(original, expected, input.count()),
                reason,
                () -> {
                    var entries =
                            db.queryForList(
                                    """
                                    select m.*,b.head_count,b.location_version,stock_conflict(m.id,m.batch_id,m.pen_id,m.happened_at,b.location_version) as conflict,
                                    (select count(*) from animal_assignment q where q.batch_id=m.batch_id and q.pen_id=m.pen_id and q.to_at is null) as tagged
                                    from stock_movement m join batch_balance b using(farm_id,batch_id,pen_id)
                                    where m.farm_id=? and m.id=? and m.corrects_id is null
                                    order by m.batch_id,m.pen_id for update of b
                                    """,
                                    farm,
                                    original);
                    require(!entries.isEmpty(), 404, "NOT_FOUND");
                    var first = entries.getFirst();
                    require((long) first.get("version") == expected, 412, "VERSION_MISMATCH");
                    int previous = (int) first.get("effective_count");
                    int difference = input.count() - previous;
                    require(previous > 0 && difference != 0, 409, "STOCK_ALREADY_CORRECTED");
                    int total = 0;
                    var animals =
                            db.queryForList(
                                    "select animal_id from animal_assignment where farm_id=? and"
                                            + " outbound_id=?",
                                    UUID.class,
                                    farm,
                                    original);
                    require(
                            input.count() == 0 || input.count() >= animals.size(),
                            409,
                            "TAGGED_REMAIN");
                    for (var line : entries) {
                        require(!(boolean) line.get("conflict"), 409, "STOCK_HISTORY_CONFLICT");
                        int delta = (int) line.get("delta");
                        total += delta;
                        long balance =
                                (long) (int) line.get("head_count")
                                        + Integer.signum(delta) * (long) difference;
                        require(
                                balance >= 0 && balance <= Integer.MAX_VALUE,
                                409,
                                "INVALID_BALANCE");
                        int departing = input.count() == 0 && delta > 0 ? animals.size() : 0;
                        require(
                                balance >= (long) line.get("tagged") - departing,
                                409,
                                "TAGGED_REMAIN");
                    }
                    boolean single = Set.of("IN", "OUT").contains(first.get("type"));
                    require(
                            single ? entries.size() == 1 : entries.size() == 2 && total == 0,
                            409,
                            "INVALID_MOVEMENT");
                    UUID event =
                            db.queryForObject(
                                    """
                                    insert into stock_event(farm_id,actor,type,reason,happened_at,corrects_id,corrected_count,correction_no)
                                    values(?,?,'CORRECTION',?,clock_timestamp(),?,?,?) returning id
                                    """,
                                    UUID.class,
                                    farm,
                                    scope.user().id(),
                                    reason,
                                    original,
                                    input.count(),
                                    expected);
                    for (var line : entries) {
                        var position =
                                new Position(
                                        (UUID) line.get("batch_id"),
                                        (UUID) line.get("pen_id"),
                                        (long) line.get("location_version"));
                        entry(
                                farm,
                                event,
                                position,
                                Integer.signum((int) line.get("delta")) * difference);
                    }
                    if (input.count() == 0 && !animals.isEmpty()) {
                        if (!single)
                            require(
                                    db.update(
                                                    """
                                                    update animal_assignment a set to_at=e.happened_at,outbound_id=e.id from stock_event e
                                                    where e.id=? and a.inbound_id=? and a.to_at is null
                                                    """,
                                                    event,
                                                    original)
                                            == animals.size(),
                                    409,
                                    "ANIMAL_MOVED");
                        require(
                                db.update(
                                                """
                                                insert into animal_assignment(farm_id,animal_id,batch_id,pen_id,from_at,inbound_id)
                                                select a.farm_id,a.animal_id,a.batch_id,a.pen_id,e.happened_at,e.id
                                                from animal_assignment a join stock_event e on e.id=?
                                                where a.outbound_id=? and not exists(select from animal_assignment x where x.animal_id=a.animal_id and x.to_at is null)
                                                """,
                                                event,
                                                original)
                                        == animals.size(),
                                409,
                                "ANIMAL_MOVED");
                        db.update(
                                "update animal set status='ACTIVE',row_version=row_version+1 where"
                                        + " id in(select animal_id from animal_assignment where"
                                        + " outbound_id=?)",
                                original);
                    }
                    return event;
                });
    }

    private void entry(UUID farm, UUID event, Position pos, int delta) {
        require(
                !db.queryForList(
                                """
                                select b.id from herd_batch b join pen p on p.farm_id=b.farm_id
                                where b.farm_id=? and b.id=? and b.archived_at is null and p.id=? and p.enabled
                                """,
                                farm,
                                pos.batchId(),
                                pos.penId())
                        .isEmpty(),
                404,
                "NOT_FOUND");
        db.update(
                """
                insert into batch_balance(farm_id,batch_id,pen_id,head_count,location_version)
                values(?,?,?,0,0) on conflict do nothing
                """,
                farm,
                pos.batchId(),
                pos.penId());
        var result =
                db.queryForMap(
                        """
                        select head_count,location_version from batch_balance where farm_id=? and batch_id=? and pen_id=? for update
                        """,
                        farm,
                        pos.batchId(),
                        pos.penId());
        require((long) result.get("location_version") == pos.version(), 412, "VERSION_MISMATCH");
        long next = (int) result.get("head_count") + (long) delta;
        require(next >= 0 && next <= Integer.MAX_VALUE, 409, "INVALID_BALANCE");
        db.update(
                """
                update batch_balance set head_count=?,location_version=location_version+1
                where farm_id=? and batch_id=? and pen_id=?
                """,
                next,
                farm,
                pos.batchId(),
                pos.penId());
        db.update(
                """
                insert into stock_entry(farm_id,event_id,batch_id,pen_id,delta,resulting_count) values(?,?,?,?,?,?)
                """,
                farm,
                event,
                pos.batchId(),
                pos.penId(),
                delta,
                next);
    }
}
