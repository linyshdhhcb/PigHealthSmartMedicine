package com.linyi.pighealth.medicine.service;

import static com.linyi.pighealth.system.exception.ApiError.*;
import com.linyi.pighealth.medicine.dto.PrescriptionStockRequests.*;
import com.linyi.pighealth.medicine.mapper.PrescriptionStockMapper;
import com.linyi.pighealth.medicine.mapper.PrescriptionStockMapper.LotRow;
import com.linyi.pighealth.medicine.vo.PrescriptionStockVO.*;
import com.linyi.pighealth.system.exception.ApiError;
import com.linyi.pighealth.system.security.Access;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Same-transaction, append-only stock accounting for actual prescription execution. */
@Service
@Transactional(propagation=Propagation.MANDATORY)
public class PrescriptionInventoryService {
    private static final BigDecimal MAX=new BigDecimal("999999999999.999");
    private final PrescriptionStockMapper mapper;
    public PrescriptionInventoryService(PrescriptionStockMapper mapper){this.mapper=mapper;}

    private <T> T one(List<T> rows){return rows.stream().findFirst().orElseThrow(()->new ApiError(404,"NOT_FOUND"));}
    private void worker(PrescriptionStockMapper.RxRow p,UUID actor){
        require(actor.equals(p.workerId())&&p.workerOk(),403,"ACTION_FORBIDDEN");
        require("ACTIVE".equals(p.status())&&p.blocked()==null,409,"RX_INVALID");
    }
    public Options options(UUID farm,UUID rx,UUID actor) {
        var p=one(mapper.prescription(farm,rx));worker(p,actor);
        return new Options(p.inventoryRequired(),!p.inventoryRequired(),mapper.options(farm,rx));
    }
    private static boolean hasReason(String s){return s!=null&&!s.isBlank();}
    private static BigDecimal quantity(BigDecimal value){
        require(value!=null&&value.signum()>0&&value.stripTrailingZeros().scale()<=3&&value.compareTo(MAX)<=0,
            422,"INVALID_STOCK_ALLOCATION");return value.setScale(3);
    }
    private List<Consumption> validate(UUID farm,UUID rx,List<Consumption> input){
        require(input!=null&&!input.isEmpty(),422,"STOCK_REQUIRED");
        require(input.size()<=100,422,"INVALID_STOCK_ALLOCATION");
        Set<UUID> expected=new HashSet<>(mapper.expectedMedicines(farm,rx)),seen=new HashSet<>(),covered=new HashSet<>();
        List<Consumption> result=new ArrayList<>();
        for(var c:input){
            require(c!=null&&c.medicineRevisionId()!=null&&c.stockLotId()!=null&&expected.contains(c.medicineRevisionId())
                &&seen.add(c.stockLotId())&&c.lotVersion()!=null&&c.lotVersion()>=0,422,"INVALID_STOCK_ALLOCATION");
            String unit=field(c.unit(),24);
            require(unit.codePoints().noneMatch(Character::isISOControl),422,"INVALID_STOCK_ALLOCATION");
            covered.add(c.medicineRevisionId());
            result.add(new Consumption(c.medicineRevisionId(),c.stockLotId(),quantity(c.quantity()),unit,c.lotVersion()));
        }
        require(covered.equals(expected),422,"STOCK_REQUIRED");
        return result.stream().sorted(Comparator.comparing(Consumption::stockLotId)).toList();
    }
    private Map<UUID,LotRow> locks(UUID farm,Collection<UUID> ids){
        List<UUID> ordered=ids.stream().distinct().sorted().toList();
        var rows=mapper.lockLots(farm,ordered);require(rows.size()==ordered.size(),404,"NOT_FOUND");
        Map<UUID,LotRow> result=new HashMap<>();rows.forEach(r->result.put(r.id(),r));return result;
    }
    private void check(Consumption c,LotRow l,LocalDate today){
        require(!l.recalled(),409,"LOT_RECALLED");
        require(c.medicineRevisionId().equals(l.medicineRevisionId())&&c.unit().equals(l.unit()),422,"INVALID_STOCK_ALLOCATION");
        require(c.lotVersion().equals(l.rowVersion()),412,"STOCK_VERSION_MISMATCH");
        require(l.expiresOn()!=null,409,"STOCK_EXPIRY_UNKNOWN");
        require(!l.expiresOn().isBefore(today),409,"STOCK_EXPIRED");
    }
    private Used append(UUID farm,UUID rx,UUID source,UUID actor,LotRow l,BigDecimal delta,String kind,
            String sourceType,String reason,UUID reversed,Map<UUID,LotRow> rows){
        var newBalance=l.balance().add(delta);
        require(newBalance.signum()>=0,409,"STOCK_INSUFFICIENT");
        require(newBalance.compareTo(MAX)<=0,409,"INVALID_STOCK_BALANCE");
        long version=l.rowVersion()+1;
        UUID event=mapper.insertLinkedEvent(farm,rx,source,l.id(),actor,kind,sourceType,delta,newBalance,version,reason,reversed);
        require(mapper.updateBalance(farm,l.id(),newBalance,version,l.rowVersion())==1,412,"STOCK_VERSION_MISMATCH");
        rows.put(l.id(),new LotRow(l.id(),l.medicineRevisionId(),l.lotNo(),l.unit(),newBalance,l.expiresOn(),version,l.recalled()));
        return new Used(l.medicineRevisionId(),l.id(),l.lotNo(),l.unit(),delta.abs(),event,null,null);
    }
    /** Called after the authorized clinical EXECUTE event insert, before status/receipt commit. */
    public List<Used> consume(UUID farm,UUID rx,UUID actor,List<Consumption> raw,String legacyReason){
        var p=one(mapper.prescription(farm,rx));worker(p,actor);
        UUID execution=mapper.executionEvent(farm,rx);require(execution!=null,409,"RX_INVALID");
        if(raw==null||raw.isEmpty()){
            require(!p.inventoryRequired()&&hasReason(legacyReason),422,"STOCK_REQUIRED");
            mapper.insertAction(farm,rx,execution,actor,"LEGACY_UNTRACKED",field(legacyReason,240));return List.of();
        }
        require(!hasReason(legacyReason),422,"INVALID_STOCK_ALLOCATION");
        var input=validate(farm,rx,raw);var rows=locks(farm,input.stream().map(Consumption::stockLotId).toList());
        LocalDate today=mapper.today(farm);
        for(var c:input){var l=rows.get(c.stockLotId());check(c,l,today);require(l.balance().compareTo(c.quantity())>=0,409,"STOCK_INSUFFICIENT");}
        UUID source=mapper.insertAction(farm,rx,execution,actor,"EXECUTION","Actual prescription stock consumption");
        List<Used> used=new ArrayList<>();
        for(var c:input)used.add(append(farm,rx,source,actor,rows.get(c.stockLotId()),c.quantity().negate(),
            "ISSUE","PRESCRIPTION","Actual prescription stock consumption",null,rows));
        return List.copyOf(used);
    }
    public Source source(UUID farm,UUID rx){
        UUID execution=mapper.executionEvent(farm,rx);require(execution!=null,404,"NOT_FOUND");
        var actions=mapper.actions(farm,rx);
        String mode=actions.isEmpty()?"HISTORICAL_UNTRACKED":actions.stream().anyMatch(a->"EXECUTION".equals(a.kind()))?"TRACKED":"LEGACY_UNTRACKED";
        var active=mapper.active(farm,rx);
        Map<UUID,BigDecimal> restoration=new HashMap<>();
        active.forEach(u->restoration.merge(u.stockLotId(),u.quantity(),BigDecimal::add));
        var opts=mapper.options(farm,rx).stream().map(o->{
            BigDecimal available=o.balance().add(restoration.getOrDefault(o.id(),BigDecimal.ZERO));
            boolean usable=available.signum()>0&&Set.of("VALID","EXPIRING").contains(o.expiryStatus());
            return new Option(o.id(),o.medicineRevisionId(),o.lotNo(),o.unit(),o.balance(),o.expiresOn(),o.rowVersion(),
                o.expiryStatus(),usable,available);
        }).toList();
        return new Source(rx,execution,actions.isEmpty()?null:actions.getFirst().id(),mode,active,actions,opts);
    }
    /** Inventory correction never changes clinical execution status or source facts. */
    public UUID correct(UUID farm,UUID rx,UUID actor,Correction raw) {
        one(mapper.lockPrescription(farm,rx));
        var current=source(farm,rx);
        require("TRACKED".equals(current.mode())&&current.latestSourceId().equals(raw.expectedSourceId()),409,"STOCK_CORRECTION_CONFLICT");
        String reason=field(raw.reason(),240);
        var replacements=validate(farm,rx,raw.consumptions());
        var prior=current.consumptions();require(!prior.isEmpty(),409,"STOCK_CORRECTION_CONFLICT");
        Set<UUID> ids=new HashSet<>();prior.forEach(p->ids.add(p.stockLotId()));replacements.forEach(c->ids.add(c.stockLotId()));
        var rows=locks(farm,ids);LocalDate today=mapper.today(farm);
        Map<UUID,BigDecimal> restores=new HashMap<>();prior.forEach(p->restores.merge(p.stockLotId(),p.quantity(),BigDecimal::add));
        for(var c:replacements){var l=rows.get(c.stockLotId());check(c,l,today);
            require(l.balance().add(restores.getOrDefault(l.id(),BigDecimal.ZERO)).compareTo(c.quantity())>=0,409,"STOCK_INSUFFICIENT");}
        UUID source=mapper.insertAction(farm,rx,current.executionEventId(),actor,"CORRECTION",reason);
        for(var u:prior)append(farm,rx,source,actor,rows.get(u.stockLotId()),u.quantity(),"REVERSAL","PRESCRIPTION_CORRECTION",reason,u.stockEventId(),rows);
        for(var c:replacements)append(farm,rx,source,actor,rows.get(c.stockLotId()),c.quantity().negate(),"ISSUE","PRESCRIPTION_CORRECTION",reason,null,rows);
        return source;
    }
}
