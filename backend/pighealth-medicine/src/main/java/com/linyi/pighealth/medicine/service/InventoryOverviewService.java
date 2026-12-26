package com.linyi.pighealth.medicine.service;

import static com.linyi.pighealth.system.exception.ApiError.*;
import com.linyi.pighealth.medicine.mapper.InventoryOverviewMapper;
import com.linyi.pighealth.medicine.dto.InventoryRequests.Threshold;
import com.linyi.pighealth.medicine.vo.InventoryOverview;
import com.linyi.pighealth.medicine.vo.InventoryOverview.*;
import com.linyi.pighealth.system.security.Access;
import java.math.BigDecimal;
import java.time.*;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class InventoryOverviewService {
    private final Access access;
    private final InventoryOverviewMapper mapper;
    public InventoryOverviewService(Access access,InventoryOverviewMapper mapper){this.access=access;this.mapper=mapper;}
    private Access.User manager(UUID farm,boolean write){var scope=access.farm(farm,write);scope.manage();access.requireWeb(scope.user());return scope.user();}
    @Transactional(isolation=Isolation.REPEATABLE_READ)
    public InventoryOverview overview(UUID farm,int days){
        manager(farm,false);require(Set.of(7,14,30).contains(days),422,"INVALID_PERIOD");
        var clock=mapper.clock(farm);var zone=ZoneId.of(clock.timezone());Instant end=clock.asOf().toInstant();
        LocalDate to=end.atZone(zone).toLocalDate(),from=to.minusDays(days-1);
        Instant start=from.atStartOfDay(zone).toInstant();
        var q=new InventoryOverviewMapper.Period(farm,zone.getId(),from,to,start.atOffset(ZoneOffset.UTC),end.atOffset(ZoneOffset.UTC));
        var groups=mapper.groups(q).stream().map(g -> new Group(g.medicineEntryId(),g.title(),g.code(),g.unit(),g.balance(),g.usableBalance(),g.prescriptionBalance(),
            g.minimumBalance(),g.thresholdVersion(),status(g.usableBalance(),g.minimumBalance()),g.lotCount(),g.expiredLotCount(),g.expiringLotCount(),g.unknownExpiryLotCount())).toList();
        var lots=mapper.lots(q);List<Alert> alerts=new ArrayList<>();
        for(var l:lots)if(l.balance().signum()>0&&!"VALID".equals(l.expiryStatus())){
            String type="UNKNOWN".equals(l.expiryStatus())?"UNKNOWN_EXPIRY":l.expiryStatus();
            alerts.add(new Alert(type,l.medicineEntryId(),l.title(),l.unit(),l.id(),l.lotNo(),l.expiresOn(),l.balance(),null));}
        for(var g:groups)if(Set.of("LOW","OUT_OF_STOCK").contains(g.stockStatus()))
            alerts.add(new Alert("LOW".equals(g.stockStatus())?"LOW_STOCK":"OUT_OF_STOCK",g.medicineEntryId(),g.title(),g.unit(),
                null,null,null,g.usableBalance(),g.minimumBalance()));
        var summary=new Summary(lots.size(),lots.stream().filter(l->l.balance().signum()>0).count(),
            lots.stream().filter(l->l.balance().signum()==0).count(),groups.stream().mapToLong(Group::expiredLotCount).sum(),
            groups.stream().mapToLong(Group::expiringLotCount).sum(),groups.stream().mapToLong(Group::unknownExpiryLotCount).sum(),
            groups.stream().filter(g->"LOW".equals(g.stockStatus())).count(),groups.stream().filter(g->"OUT_OF_STOCK".equals(g.stockStatus())).count(),
            groups.stream().filter(g->g.minimumBalance()==null).count());
        return new InventoryOverview(end,new Window(days,from,to,start,end),summary,groups,List.copyOf(alerts),mapper.trend(q));
    }
    private static String status(BigDecimal balance,BigDecimal minimum){
        return balance.signum()==0?"OUT_OF_STOCK":minimum==null?"UNCONFIGURED":balance.compareTo(minimum)<=0?"LOW":"OK";
    }
    @Transactional
    public UUID threshold(UUID farm,Threshold input){
        var u=manager(farm,true);require(input!=null&&input.medicineEntryId()!=null,422,"INVALID_STOCK_THRESHOLD");
        String unit=field(input.unit(),24);
        require(unit.codePoints().noneMatch(Character::isISOControl),422,"INVALID_STOCK_THRESHOLD");
        BigDecimal minimum=input.minimumBalance();
        require(minimum==null||(minimum.signum()>=0&&minimum.stripTrailingZeros().scale()<=3&&minimum.compareTo(new BigDecimal("999999999999.999"))<=0),422,"INVALID_STOCK_THRESHOLD");
        BigDecimal normalized=minimum==null?null:minimum.setScale(3);
        long expected=access.version();require(expected>=0,422,"INVALID_STOCK_THRESHOLD");
        return access.command(u,farm,Arrays.asList(input.medicineEntryId(),Base64.getEncoder().encodeToString(unit.getBytes(java.nio.charset.StandardCharsets.UTF_8)),normalized,expected),null,()->{
            require(!mapper.medicine(input.medicineEntryId()).isEmpty(),404,"NOT_FOUND");
            var old=mapper.lockThreshold(farm,input.medicineEntryId(),unit);
            if(old.isEmpty()){require(expected==0,412,"VERSION_MISMATCH");return mapper.insertThreshold(farm,input.medicineEntryId(),unit,normalized,u.id());}
            var row=old.getFirst();require(row.rowVersion()==expected,412,"VERSION_MISMATCH");
            require(mapper.updateThreshold(row.id(),expected,normalized,u.id())==1,412,"VERSION_MISMATCH");return row.id();
        });
    }
}
