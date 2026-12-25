package com.linyi.pighealth.farm.service.impl;

import static com.linyi.pighealth.system.exception.ApiError.require;
import com.linyi.pighealth.farm.mapper.DigitalScreenMapper;
import com.linyi.pighealth.farm.service.DigitalScreenService;
import com.linyi.pighealth.farm.service.SmartFarmService;
import com.linyi.pighealth.farm.vo.DigitalScreenSnapshot;
import com.linyi.pighealth.farm.vo.DigitalScreenSnapshot.*;
import java.math.*;
import java.time.*;
import java.util.*;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class DigitalScreenServiceImpl implements DigitalScreenService {
    private final SmartFarmService farmService;
    private final DigitalScreenMapper mapper;

    public DigitalScreenServiceImpl(SmartFarmService farmService, DigitalScreenMapper mapper) {
        this.farmService = farmService;
        this.mapper = mapper;
    }

    @Override
    @Transactional(isolation = Isolation.REPEATABLE_READ)
    public DigitalScreenSnapshot snapshot(UUID farmId, int days) {
        // Reuse the actual manager authorization, current-state ledger, and database
        // transaction timestamp; all other aggregates join this same transaction.
        var current = farmService.snapshot(farmId);
        require(Set.of(7,14,30).contains(days),422,"INVALID_PERIOD");
        ZoneId zone = ZoneId.of(current.farm().timezone());
        LocalDate to = current.asOf().atZone(zone).toLocalDate(), from = to.minusDays(days-1);
        Instant start = from.atStartOfDay(zone).toInstant();
        var q = new DigitalScreenMapper.Period(farmId, zone.getId(), from, to,
            start.atOffset(ZoneOffset.UTC), current.asOf().atOffset(ZoneOffset.UTC));
        List<TrendDay> trend = mapper.trend(q);
        var t = current.totals();
        var houses = current.houses().stream().map(h -> new HouseStock(h.id(),h.code(),h.name(),
            h.stockCount(),h.pens().size(),(int)h.pens().stream().filter(p->"RECORDED".equals(p.stockState())).count(),
            h.activeIncidentCount(),h.status(),h.pens().stream().map(p -> new PenStock(p.id(),p.code(),p.name(),
                p.status(),p.stockCount(),p.stockState(),p.activeIncidentCount())).toList())).toList();
        var stock = new Stock(t.stockCount(),t.houseCount(),t.penCount(),t.enabledHouseCount(),t.enabledPenCount(),
            t.recordedPenCount(),t.unrecordedPenCount(),t.batchCount(),houses);
        var incidents = current.houses().stream().flatMap(h -> h.pens().stream().flatMap(p -> p.incidents()
            .stream().map(i -> new ActiveIncident(i.id(),h.id(),h.name(),p.id(),p.name(),i.batchId(),i.batchCode(),
                i.state(),i.priority(),i.occurredAt(),i.receivedAt(),i.affectedCount(),i.countUnknown())))).toList();
        var health = new Health(t.activeIncidentCount(),incidents.stream().filter(i->"HIGH".equals(i.priority())).count(),
            incidents.stream().filter(ActiveIncident::countUnknown).count(),trend.stream().mapToLong(TrendDay::reportedIncidents).sum(),
            trend.stream().mapToLong(TrendDay::closedIncidents).sum(),incidents.stream().sorted(
                Comparator.comparing(ActiveIncident::receivedAt).reversed().thenComparing(ActiveIncident::id)).limit(8).toList());
        long due=trend.stream().mapToLong(TrendDay::inspectionDue).sum(),
            done=trend.stream().mapToLong(TrendDay::inspectionDone).sum(),
            timely=trend.stream().mapToLong(TrendDay::inspectionTimely).sum();
        var inspection=new Inspection(due,done,timely,due-done,rate(done,due),rate(timely,due));
        var p=mapper.prevention(q);
        var prevention=new Prevention(p.activePlans(),p.activeTargets(),p.overdueTargets(),p.dueTargets(),
            p.targetCount(),p.completedCount(),rate(p.completedCount(),p.targetCount()));
        var phases=mapper.casePhases(farmId).stream().collect(Collectors.toMap(PhaseCount::phase,PhaseCount::count));
        var phaseCounts=List.of("ASSESSMENT","ACTIVE","PAUSED","REVIEW","READY","CLOSED").stream()
            .map(s -> new PhaseCount(s,phases.getOrDefault(s,0L))).toList();
        var cases=new Cases(phaseCounts.stream().filter(c->!"CLOSED".equals(c.phase())).mapToLong(PhaseCount::count).sum(),
            trend.stream().mapToLong(TrendDay::newCases).sum(),trend.stream().mapToLong(TrendDay::closedCases).sum(),phaseCounts);
        var m=mapper.medicine(q);
        var medicine=new Medicine(m.lotCount(),m.inStockLotCount(),m.emptyLotCount(),m.expiredLotCount(),
            m.expiringLotCount(),m.unknownExpiryLotCount(),m.medicineCount(),mapper.medicineUnits(farmId),m.movementsInPeriod());
        return new DigitalScreenSnapshot(current.asOf(),current.farm(),new Window(days,from,to,start,current.asOf()),
            stock,health,inspection,prevention,cases,medicine,trend);
    }

    private static BigDecimal rate(long numerator,long denominator) {
        return denominator==0 ? null : BigDecimal.valueOf(numerator).multiply(BigDecimal.valueOf(100))
            .divide(BigDecimal.valueOf(denominator),2,RoundingMode.HALF_UP);
    }
}
