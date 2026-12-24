package com.linyi.pighealth.farm;

import static com.linyi.pighealth.system.ApiError.*;

import com.linyi.pighealth.system.*;
import com.linyi.pighealth.system.Access.Scope;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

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

    public Object ledger(UUID farm) {
        access.farm(farm, false).manage();
        return db.queryForList(
                """
                               select e.id,e.type,e.happened_at as "happenedAt",e.reason,h.code,p.name as pen,
                               l.delta,l.resulting_count as balance,
                (select string_agg(a.ear_tag,', ' order by a.ear_tag) from animal_assignment q join animal a on a.id=q.animal_id
                where (l.delta<0 and q.outbound_id=e.id) or (l.delta>0 and q.inbound_id=e.id)) as "earTags"
                from stock_entry l join stock_event e on e.id=l.event_id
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
