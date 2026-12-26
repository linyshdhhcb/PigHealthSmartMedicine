package com.linyi.pighealth.medicine.service.impl;

import com.linyi.pighealth.medicine.enums.InventoryMovementKind;

import com.linyi.pighealth.medicine.service.InventoryService;


import com.linyi.pighealth.medicine.vo.MedicineEventVO;

import com.linyi.pighealth.medicine.vo.MedicineLotVO;

import com.linyi.pighealth.medicine.vo.MedicineOptionVO;

import com.linyi.pighealth.medicine.dto.InventoryRequests.Movement;
import com.linyi.pighealth.medicine.dto.InventoryRequests.NewLot;
import com.linyi.pighealth.medicine.dto.InventoryRequests.Supply;
import com.linyi.pighealth.medicine.vo.SupplyReceipt;

import static com.linyi.pighealth.system.exception.ApiError.*;

import com.linyi.pighealth.system.security.Access;
import com.linyi.pighealth.system.exception.ApiError;
import com.linyi.pighealth.medicine.mapper.InventoryMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.*;

@Service
@Transactional
public class InventoryServiceImpl implements InventoryService {
    private static final BigDecimal MAX = new BigDecimal("999999999999.999");
    private final Access access;
    private final InventoryMapper mapper;
    private final com.linyi.pighealth.medicine.service.PrescriptionInventoryService prescriptionInventory;

    public InventoryServiceImpl(Access access, InventoryMapper mapper, com.linyi.pighealth.medicine.service.PrescriptionInventoryService prescriptionInventory) {
        this.access = access;
        this.mapper = mapper;
        this.prescriptionInventory = prescriptionInventory;
    }

    private Access.User manager(UUID farm, boolean write) {
        var scope = access.farm(farm, write);
        scope.manage();
        access.requireWeb(scope.user());
        return scope.user();
    }

    private static <T> T one(List<T> rows) {
        return rows.stream().findFirst()
                .orElseThrow(() -> new ApiError(404, "NOT_FOUND"));
    }

    private static BigDecimal quantity(BigDecimal value, boolean zeroAllowed) {
        require(value != null && value.signum() >= 0
                && (zeroAllowed || value.signum() > 0)
                && value.stripTrailingZeros().scale() <= 3 && value.compareTo(MAX) <= 0,
                422, "INVALID_STOCK_QUANTITY");
        return value.setScale(3);
    }

    private static String identifier(String value, int max) {
        String result = field(value, max);
        require(result.codePoints().noneMatch(Character::isISOControl),
                422, "INVALID_STOCK_IDENTIFIER");
        return result;
    }

    @Override
    public Object prescriptionSource(UUID farm,UUID prescription){
        manager(farm,false);return prescriptionInventory.source(farm,prescription);
    }
    @Override
    public UUID correctPrescription(UUID farm,UUID prescription,com.linyi.pighealth.medicine.dto.PrescriptionStockRequests.Correction input){
        var actor=manager(farm,true);
        require(input!=null&&input.expectedSourceId()!=null,422,"INVALID_STOCK_ALLOCATION");
        String reason=field(input.reason(),240);
        return access.command(actor,farm,input,reason,()->prescriptionInventory.correct(farm,prescription,actor.id(),input));
    }

    @Override
    public List<MedicineOptionVO> medicines(UUID farm) {
        manager(farm, false);
        // Inventory metadata is not a clinical recommendation; validity is displayed separately.
        return mapper.findMedicines();
    }

    @Override
    public List<MedicineLotVO> lots(UUID farm) {
        manager(farm, false);
        return mapper.findLots(farm);
    }

    @Override
    public List<MedicineEventVO> events(UUID farm, UUID lot, long before) {
        manager(farm, false);
        one(mapper.findLot(farm,lot));
        require(before>=0, 422, "DOMAIN_VALIDATION");
        return mapper.findEvents(farm,lot,before);
    }

    private static String b64(String text) {
        return Base64.getEncoder().encodeToString(text.getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    @Override
    public UUID confirmExpiry(UUID farm,UUID lot,com.linyi.pighealth.medicine.dto.InventoryRequests.Expiry input){
        var actor=manager(farm,true);require(input!=null&&input.expiresOn()!=null,422,"INVALID_EXPIRY");
        String reason=field(input.reason(),240);long expected=access.version();
        one(mapper.findLot(farm,lot));
        return access.command(actor,farm,List.of(input.expiresOn(),expected),reason,()->{
            var row=one(mapper.lockLot(farm,lot));
            require(row.getRowVersion()==expected,412,"VERSION_MISMATCH");
            require(row.getExpiresOn()==null,409,"STOCK_EXPIRY_ALREADY_KNOWN");
            // This one-time unknown->verified metadata confirmation is not a stock
            // movement; the balance ledger version stays unchanged, audited by receipt.
            require(mapper.confirmExpiry(farm,lot,input.expiresOn(),expected)==1,409,"STOCK_EXPIRY_ALREADY_KNOWN");
            return lot;
        });
    }

    @Override
    public UUID receive(UUID farm, NewLot raw) {
        var user = manager(farm, true);
        require(raw != null && raw.medicineRevisionId()!=null,422,"DOMAIN_VALIDATION");
        var input = new NewLot(raw.medicineRevisionId(),identifier(raw.lotNo(),80),
                identifier(raw.unit(),24),raw.expiresOn(),quantity(raw.quantity(),false),
                field(raw.reason(),240));
        return access.command(user,farm,List.of(input.medicineRevisionId(),b64(input.lotNo()),b64(input.unit()),Objects.toString(input.expiresOn(),""),input.quantity()),input.reason(),() -> {
            var entries = mapper.findPublishedEntry(input.medicineRevisionId());
            require(!entries.isEmpty(),409,"MEDICINE_CHANGED");
            UUID entry = entries.getFirst();
            require(mapper.findLotByNaturalKey(farm,entry,input.lotNo()).isEmpty(),409,"STOCK_LOT_EXISTS");
            UUID lot = mapper.insertLot(farm,entry,input.medicineRevisionId(),input.lotNo(),input.unit(),input.expiresOn());
            append(farm,lot,user.id(),"RECEIPT",input.quantity(),input.quantity(),1,input.reason(),null);
            return lot;
        });
    }

    @Override
    public List<SupplyReceipt> receipts(UUID farm, UUID lot) {
        manager(farm, false);
        one(mapper.findLot(farm, lot));
        return mapper.receipts(farm, lot);
    }

    @Override
    public UUID supply(UUID farm, UUID lot, Supply input) {
        var actor = manager(farm, true);
        long version = access.version();
        String action = field(input.action(), 10);
        String reason = field(input.reason(), 240);
        boolean purchase = action.equals("PURCHASE"), recall = action.equals("RECALL");
        require(purchase || recall || action.equals("RETURN"), 422, "INVALID_REQUEST");
        require(recall == (input.receiptId() == null) && (purchase || recall) == (input.quantity() == null)
                && (purchase || input.supplier() == null && input.reference() == null), 422, "INVALID_REQUEST");
        String supplier = purchase ? identifier(input.supplier(), 100) : "";
        String reference = purchase ? identifier(input.reference(), 80) : "";
        BigDecimal amount = purchase || recall ? null : quantity(input.quantity(), false);
        var fingerprint = List.of(action, version, Objects.toString(input.receiptId(), ""),
                b64(supplier), b64(reference), Objects.toString(amount, ""));
        return access.command(actor, farm, fingerprint, reason, () -> {
            var row = one(mapper.lockLot(farm, lot));
            require(row.getRowVersion() == version, 412, "VERSION_MISMATCH");
            if (recall) {
                require(mapper.recall(farm, lot, reason) == 1, 409, "LOT_RECALLED");
                return lot;
            }
            var receipt = mapper.receipts(farm, lot).stream()
                    .filter(r -> r.receiptId().equals(input.receiptId())).findFirst()
                    .orElseThrow(() -> new ApiError(404, "NOT_FOUND"));
            if (purchase) {
                require(receipt.supplier() == null, 409, "SUPPLY_CONFLICT");
                mapper.supply(farm, lot, receipt.receiptId(), receipt.receiptId(), actor.id(), supplier, reference);
                return receipt.receiptId();
            }
            require(receipt.supplier() != null && receipt.returned().add(amount).compareTo(receipt.received()) <= 0
                    && row.getBalance().compareTo(amount) >= 0, 409, "SUPPLY_CONFLICT");
            UUID event = append(farm, lot, actor.id(), "ISSUE", amount.negate(), row.getBalance().subtract(amount),
                    version + 1, "退供 · " + field(reason, 230), null);
            mapper.supply(farm, lot, event, receipt.receiptId(), actor.id(), receipt.supplier(), receipt.reference());
            return event;
        });
    }

    @Override
    public UUID move(UUID farm, UUID lot, Movement raw) {
        var user = manager(farm,true);
        require(raw!=null && InventoryMovementKind.supports(raw.kind()),
                422,"INVALID_STOCK_MOVEMENT");
        var kind = InventoryMovementKind.valueOf(raw.kind());
        boolean reversal = kind == InventoryMovementKind.REVERSAL;
        require(reversal ? raw.quantity()==null && raw.reversedEventId()!=null
                         : raw.reversedEventId()==null,422,"INVALID_STOCK_MOVEMENT");
        var input = new Movement(raw.kind(),reversal?null:quantity(raw.quantity(),kind == InventoryMovementKind.COUNT),
                raw.reversedEventId(),field(raw.reason(),240));
        // Scope is checked before replay; replay never bypasses the same-lot check.
        one(mapper.findLot(farm,lot));
        long expected = access.version();
        // Bind the expected version into the idempotency digest as well as the payload.
        return access.command(user,farm,List.of(input.kind(),Objects.toString(input.quantity(),""),Objects.toString(input.reversedEventId(),""),expected),input.reason(),() -> {
            var row = one(mapper.lockLot(farm,lot));
            long version = row.getRowVersion();
            require(version==expected,412,"VERSION_MISMATCH");
            BigDecimal current = row.getBalance();
            if (kind == InventoryMovementKind.ISSUE || kind == InventoryMovementKind.RECEIPT)
                require(row.getRecallReason() == null, 409, "LOT_RECALLED");
            BigDecimal delta;
            if (reversal) {
                var original = one(mapper.findOriginalEvent(farm,lot,input.reversedEventId()));
                require("MANUAL".equals(original.getSourceType()),409,"STOCK_PRESCRIPTION_LINKED");
                require(!"REVERSAL".equals(original.getKind()) && !Boolean.TRUE.equals(original.getReversed())
                        && original.getVersion()==version,
                        409,"STOCK_REVERSAL_CONFLICT");
                delta = original.getDelta().negate();
            } else if (kind == InventoryMovementKind.COUNT) {
                delta = input.quantity().subtract(current);
            } else {
                delta = kind == InventoryMovementKind.ISSUE ? input.quantity().negate() : input.quantity();
            }
            BigDecimal balance = current.add(delta);
            require(balance.signum()>=0 && balance.compareTo(MAX)<=0,409,"INVALID_STOCK_BALANCE");
            return append(farm,lot,user.id(),input.kind(),delta,balance,version+1,input.reason(),input.reversedEventId());
        });
    }

    private UUID append(UUID farm, UUID lot, UUID actor, String kind,
            BigDecimal delta, BigDecimal balance, long version, String reason, UUID reversed) {
        UUID event = mapper.insertEvent(farm,lot,actor,kind,delta,balance,version,reason,reversed);
        require(mapper.updateBalance(balance,version,farm,lot,version-1)==1,412,"VERSION_MISMATCH");
        return event;
    }
}
