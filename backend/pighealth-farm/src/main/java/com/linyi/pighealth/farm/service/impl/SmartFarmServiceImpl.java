package com.linyi.pighealth.farm.service.impl;

import com.linyi.pighealth.farm.mapper.SmartFarmMapper;
import com.linyi.pighealth.farm.service.SmartFarmService;
import com.linyi.pighealth.farm.vo.SmartFarmSnapshot;
import com.linyi.pighealth.farm.vo.SmartFarmSnapshot.*;
import com.linyi.pighealth.system.security.Access;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class SmartFarmServiceImpl implements SmartFarmService {
    private final SmartFarmMapper mapper;
    private final Access access;

    public SmartFarmServiceImpl(SmartFarmMapper mapper, Access access) {
        this.mapper = mapper;
        this.access = access;
    }

    // Access locks the session and active farm; PostgreSQL read-only transactions
    // would reject those locks. This operation never modifies domain records.
    @Override
    @Transactional(isolation = Isolation.REPEATABLE_READ)
    public SmartFarmSnapshot snapshot(UUID farmId) {
        var scope = access.farm(farmId, false);
        scope.manage();
        access.requireWeb(scope.user());
        mapper.constrainReadPlanning();
        var farm = mapper.farm(farmId);
        var houseRows = mapper.houses(farmId);
        var penRows = by(mapper.pens(farmId), SmartFarmMapper.PenRow::houseId);
        var stocks = by(mapper.stocks(farmId), SmartFarmMapper.StockRow::penId);
        var incidents = by(mapper.activeIncidents(farmId, scope.user().id()), SmartFarmMapper.IncidentRow::penId);

        List<House> houses = new ArrayList<>();
        Set<UUID> occupiedBatches = new HashSet<>();
        int penCount = 0, enabledHouses = 0, enabledPens = 0, recordedPens = 0, incidentCount = 0;
        long stockCount = 0L;
        for (var h : houseRows) {
            List<Pen> pens = new ArrayList<>();
            long houseStock = 0L;
            int houseIncidents = 0;
            if (h.enabled()) enabledHouses++;
            for (var p : penRows.getOrDefault(h.id(), List.of())) {
                var penStocks = stocks.getOrDefault(p.id(), List.of()).stream()
                    .map(row -> new Stock(row.batchId(), row.batchCode(), row.count())).toList();
                var penIncidents = incidents.getOrDefault(p.id(), List.of()).stream()
                    .map(row -> new Incident(row.id(), row.batchId(), row.batchCode(), row.state(),
                            row.occurredAt().toInstant(), row.receivedAt().toInstant(),
                            row.priority(), row.affectedCount(), row.countUnknown())).toList();
                long count = penStocks.stream().mapToLong(Stock::count).sum();
                boolean recorded = !penStocks.isEmpty();
                penStocks.stream().filter(s -> s.count() > 0).map(Stock::batchId).forEach(occupiedBatches::add);
                boolean enabled = h.enabled() && p.enabled();
                pens.add(new Pen(p.id(), p.code(), p.name(), state(enabled), count,
                    recorded ? "RECORDED" : "NOT_RECORDED", penStocks, penIncidents.size(), penIncidents));
                penCount++;
                if (enabled) enabledPens++;
                if (recorded) recordedPens++;
                houseStock += count;
                houseIncidents += penIncidents.size();
            }
            houses.add(new House(h.id(), h.code(), h.name(), state(h.enabled()), houseStock,
                houseIncidents, List.copyOf(pens)));
            stockCount += houseStock;
            incidentCount += houseIncidents;
        }
        return new SmartFarmSnapshot(farm.asOf().toInstant(),
            new Farm(farm.id(), farm.code(), farm.name(), farm.timezone(), farm.status()),
            new Totals(houses.size(), penCount, enabledHouses, enabledPens, stockCount, recordedPens,
                penCount - recordedPens, incidentCount, occupiedBatches.size()), List.copyOf(houses));
    }

    private static String state(boolean enabled) { return enabled ? "ENABLED" : "DISABLED"; }

    private static <T> Map<UUID,List<T>> by(List<T> rows, Function<T,UUID> key) {
        return rows.stream().collect(Collectors.groupingBy(key));
    }
}
