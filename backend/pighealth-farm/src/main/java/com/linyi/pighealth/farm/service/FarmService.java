package com.linyi.pighealth.farm.service;

import com.linyi.pighealth.farm.dto.FarmRequests.Correction;
import com.linyi.pighealth.farm.dto.FarmRequests.Movement;
import com.linyi.pighealth.farm.dto.FarmRequests.Position;
import com.linyi.pighealth.farm.dto.FarmRequests.Site;

import com.linyi.pighealth.system.security.Access;

import static com.linyi.pighealth.system.exception.ApiError.*;


import com.linyi.pighealth.system.security.Access.Scope;

import com.linyi.pighealth.farm.mapper.FarmServiceMapper;
import com.linyi.pighealth.farm.vo.StockLedger;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.*;

@Service
@Transactional
public class FarmService {



    private final FarmServiceMapper mapper;
    private final Access access;

    public FarmService(FarmServiceMapper mapper, Access access) {
        this.mapper = mapper;
        this.access = access;
    }

    // Resolve both levels on the server. An empty assignment never means the entire site.
    public Object directory(UUID farm) {
        Scope scope = access.farm(farm, false);
        var houses =
                mapper.findHouses(farm);
        var pens =
                mapper.findPens(farm);
        var balances =
                mapper.findBalances(farm);
        var batches =
                mapper.findBatches(farm);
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
            houses.removeIf(h -> !visibleHouses.contains(h.getId()));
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
                !mapper.findBatch(farm, batch)
                        .isEmpty(),
                404,
                "NOT_FOUND");
        OffsetDateTime cursorTime = null;
        if (at == null && cursor != null) {
            var times = mapper.findCursorTime(farm, batch, cursor);
            require(!times.isEmpty(), 400, "INVALID_CURSOR");
            cursorTime = times.getFirst();
        }
        // Rank whole events so transfers never straddle page boundaries.
        var items = mapper.findLocations(farm, batch, at, cursor, cursorTime, limit + 1);
        var result = new LinkedHashMap<String, Object>();
        boolean more = at == null && items.removeIf(row -> (long) row.get("seq") > limit);
        items.forEach(row -> row.remove("seq"));
        result.put("items", items);
        result.put("nextCursor", more ? items.getLast().get("eventId") : null);
        return result;
    }

    public Object ledger(UUID farm) {
        access.farm(farm, false).manage();
        return mapper.findLedger(farm, null, null, 200).stream().limit(200).toList();
    }

    public StockLedger ledgerPage(UUID farm, UUID cursor, UUID event, int limit) {
        access.farm(farm, false).manage();
        require(limit > 0 && limit <= 100 && (cursor == null || event == null), 400, "INVALID_REQUEST");
        var entries = mapper.findLedger(farm, cursor, event, limit + 1);
        require(event == null || !entries.isEmpty(), 404, "NOT_FOUND");
        var ids = entries.stream().map(StockLedger.Entry::id).distinct().toList();
        UUID next = null;
        if (ids.size() > limit) {
            entries.removeIf(row -> row.id().equals(ids.getLast()));
            next = ids.get(limit - 1);
        }
        return new StockLedger(entries, next, cursor == null ? mapper.exitTotals(farm) : List.of());
    }

    private void parent(UUID farm, UUID id) {
        require(
                !mapper.findEnabledHouse(farm, id)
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
                        return mapper.insertBatch(farm, code);
                    String name = field(input.name(), 80);
                    if (kind.equals("houses"))
                        return mapper.insertHouse(farm, code, name);
                    parent(farm, input.houseId());
                    return mapper.insertPen(farm, input.houseId(), code, name);
                });
    }

    public List<Map<String, Object>> blockers(UUID farm, UUID id) {
        access.farm(farm, false).manage();
        require(
                !mapper.findBlockerBatch(farm, id)
                        .isEmpty(),
                404,
                "NOT_FOUND");
        return pending(farm, id);
    }

    private List<Map<String, Object>> pending(UUID farm, UUID id) {
        return mapper.findPendingDependencies(farm, id);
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
                            !mapper.findSite(table, farm, id)
                                    .isEmpty(),
                            404,
                            "NOT_FOUND");
                    if (archive) {
                        require(
                                mapper.findRemainingStock(farm, id)
                                        .isEmpty(),
                                409,
                                "STOCK_REMAINS");
                        require(pending(farm, id).isEmpty(), 409, "BATCH_PENDING");
                        mapper.finishPausedPlans(farm, id);
                        require(
                                mapper.archiveBatch(id, access.version())
                                        == 1,
                                412,
                                "VERSION_MISMATCH");
                    } else {
                        if (!enable && table.equals("house"))
                            require(
                                    mapper.findActivePens(id)
                                            .isEmpty(),
                                    409,
                                    "ACTIVE_PENS");
                        if (!enable && table.equals("pen"))
                            require(
                                    mapper.findPenStock(id)
                                            .isEmpty(),
                                    409,
                                    "STOCK_REMAINS");
                        if (enable && table.equals("pen"))
                            parent(
                                    farm,
                                    mapper.findParentHouse(id));
                        require(
                                mapper.updateSiteEnabled(table, enable, id, access.version())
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
                    require(body.occurredAt() == null || !body.occurredAt().isAfter(OffsetDateTime.now()),
                            422, "INVALID_TIME");
                    require(body.exitCategory() == null || (from != null && to == null
                            && Set.of("DEATH", "CULL", "SALE", "OTHER").contains(body.exitCategory())),
                            422, "INVALID_EXIT_CATEGORY");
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
                                mapper.findRegisteredAnimals(farm, from.batchId(), from.penId());
                        require(
                                new HashSet<>(registered).containsAll(animals),
                                409,
                                "ANIMAL_MOVED");
                        var counts =
                                mapper.findCurrentCounts(farm, from.batchId(), from.penId(), from.version());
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
                            mapper.insertStockEvent(farm, scope.user().id(), type, body.reason(),
                                    body.occurredAt(), body.exitCategory());
                    if (from != null) entry(farm, event, from, -body.count());
                    if (to != null) entry(farm, event, to, body.count());
                    for (UUID animal : animals) {
                        require(
                                mapper.closeAssignment(event, animal, farm, from.batchId(), from.penId())
                                        == 1,
                                409,
                                "ANIMAL_MOVED");
                        if (to != null)
                            mapper.openAssignment(animal, to.batchId(), to.penId(), event);
                        mapper.updateAnimalStatus(to == null ? "EXITED" : "ACTIVE", animal, farm);
                    }
                    return event;
                });
    }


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
                            mapper.lockCorrectionEntries(farm, original);
                    require(!entries.isEmpty(), 404, "NOT_FOUND");
                    var first = entries.getFirst();
                    require((long) first.get("version") == expected, 412, "VERSION_MISMATCH");
                    int previous = (int) first.get("effective_count");
                    int difference = input.count() - previous;
                    require(previous > 0 && difference != 0, 409, "STOCK_ALREADY_CORRECTED");
                    int total = 0;
                    var animals =
                            mapper.findDepartedAnimals(farm, original);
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
                            mapper.insertCorrection(farm, scope.user().id(), reason, original, input.count(), expected);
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
                                    mapper.closeCorrectedAssignment(event, original)
                                            == animals.size(),
                                    409,
                                    "ANIMAL_MOVED");
                        require(
                                mapper.restoreAssignments(event, original)
                                        == animals.size(),
                                409,
                                "ANIMAL_MOVED");
                        mapper.restoreAnimals(original);
                    }
                    return event;
                });
    }

    private void entry(UUID farm, UUID event, Position pos, int delta) {
        require(
                !mapper.findValidPosition(farm, pos.batchId(), pos.penId())
                        .isEmpty(),
                404,
                "NOT_FOUND");
        mapper.initializeBalance(farm, pos.batchId(), pos.penId());
        var result =
                mapper.lockBalance(farm, pos.batchId(), pos.penId());
        require(result.getLocationVersion() == pos.version(), 412, "VERSION_MISMATCH");
        long next = result.getHeadCount() + (long) delta;
        require(next >= 0 && next <= Integer.MAX_VALUE, 409, "INVALID_BALANCE");
        mapper.updateBalance(next, farm, pos.batchId(), pos.penId());
        mapper.insertStockEntry(farm, event, pos.batchId(), pos.penId(), delta, next);
    }
}
