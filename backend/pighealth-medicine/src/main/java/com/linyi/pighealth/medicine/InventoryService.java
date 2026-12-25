package com.linyi.pighealth.medicine;

import static com.linyi.pighealth.system.ApiError.*;

import com.linyi.pighealth.system.Access;
import com.linyi.pighealth.system.ApiError;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;

@Service
@Transactional
public class InventoryService {
    record NewLot(UUID medicineRevisionId, String lotNo, String unit,
            LocalDate expiresOn, BigDecimal quantity, String reason) {}
    record Movement(String kind, BigDecimal quantity, UUID reversedEventId, String reason) {}
    private static final BigDecimal MAX = new BigDecimal("999999999999.999");
    private final Access access;
    private final JdbcTemplate db;

    InventoryService(Access access, JdbcTemplate db) {
        this.access = access;
        this.db = db;
    }

    private Access.User manager(UUID farm, boolean write) {
        var scope = access.farm(farm, write);
        scope.manage();
        access.requireWeb(scope.user());
        return scope.user();
    }

    private Map<String,Object> one(String sql, Object... args) {
        return db.queryForList(sql, args).stream().findFirst()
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

    public Object medicines(UUID farm) {
        manager(farm, false);
        // Inventory metadata is not a clinical recommendation; validity is displayed separately.
        return db.queryForList("""
            select id,entry_id as "entryId",title,code,revision,valid
            from catalog_state where kind='MEDICINE' and status='PUBLISHED'
            order by title,code
            """);
    }

    public Object lots(UUID farm) {
        manager(farm, false);
        return db.queryForList("""
            select l.id,l.medicine_revision_id as "medicineRevisionId",
              r.title,r.code,r.revision,r.status as "catalogStatus",r.valid,
              l.lot_no as "lotNo",l.unit,l.expires_on as "expiresOn",
              l.balance,l.row_version as "rowVersion",l.created_at as "createdAt"
            from medicine_stock_lot l join catalog_state r on r.id=l.medicine_revision_id
            where l.farm_id=? order by r.title,l.lot_no
            """, farm);
    }

    public Object events(UUID farm, UUID lot, long before) {
        manager(farm, false);
        one("select id from medicine_stock_lot where farm_id=? and id=?", farm, lot);
        require(before>=0, 422, "DOMAIN_VALIDATION");
        return db.queryForList("""
            select e.id,e.kind,e.delta,e.balance,e.version,e.reason,
               e.happened_at as "happenedAt",a.login_norm as actor,
               e.reversed_event_id as "reversedEventId",
               exists(select 1 from medicine_stock_event b where b.reversed_event_id=e.id) as reversed
            from medicine_stock_event e join account a on a.id=e.actor
            where e.farm_id=? and e.lot_id=? and (?=0 or e.version<?)
            order by e.version desc limit 100
            """, farm, lot, before, before);
    }

    private static String b64(String text) {
        return Base64.getEncoder().encodeToString(text.getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    public UUID receive(UUID farm, NewLot raw) {
        var user = manager(farm, true);
        require(raw != null && raw.medicineRevisionId()!=null,422,"DOMAIN_VALIDATION");
        var input = new NewLot(raw.medicineRevisionId(),identifier(raw.lotNo(),80),
                identifier(raw.unit(),24),raw.expiresOn(),quantity(raw.quantity(),false),
                field(raw.reason(),240));
        return access.command(user,farm,List.of(input.medicineRevisionId(),b64(input.lotNo()),b64(input.unit()),Objects.toString(input.expiresOn(),""),input.quantity()),input.reason(),() -> {
            var entries = db.queryForList("""
                select entry_id from catalog_revision
                where id=? and kind='MEDICINE' and status='PUBLISHED' for share
                """, input.medicineRevisionId());
            require(!entries.isEmpty(),409,"MEDICINE_CHANGED");
            UUID entry = (UUID)entries.getFirst().get("entry_id");
            require(db.queryForList("""
                select id from medicine_stock_lot where farm_id=? and medicine_entry_id=? and lot_no=?
                """,farm,entry,input.lotNo()).isEmpty(),409,"STOCK_LOT_EXISTS");
            UUID lot = db.queryForObject("""
                insert into medicine_stock_lot(farm_id,medicine_entry_id,medicine_revision_id,lot_no,unit,expires_on)
                values (?,?,?,?,?,?) returning id
                """,UUID.class,farm,entry,input.medicineRevisionId(),input.lotNo(),input.unit(),input.expiresOn());
            append(farm,lot,user.id(),"RECEIPT",input.quantity(),input.quantity(),1,input.reason(),null);
            return lot;
        });
    }

    public UUID move(UUID farm, UUID lot, Movement raw) {
        var user = manager(farm,true);
        require(raw!=null && raw.kind()!=null && Set.of("RECEIPT","ISSUE","COUNT","REVERSAL").contains(raw.kind()),
                422,"INVALID_STOCK_MOVEMENT");
        boolean reversal = raw.kind().equals("REVERSAL");
        require(reversal ? raw.quantity()==null && raw.reversedEventId()!=null
                         : raw.reversedEventId()==null,422,"INVALID_STOCK_MOVEMENT");
        var input = new Movement(raw.kind(),reversal?null:quantity(raw.quantity(),raw.kind().equals("COUNT")),
                raw.reversedEventId(),field(raw.reason(),240));
        // Scope is checked before replay; replay never bypasses the same-lot check.
        one("select id from medicine_stock_lot where farm_id=? and id=?",farm,lot);
        long expected = access.version();
        // Bind the expected version into the idempotency digest as well as the payload.
        return access.command(user,farm,List.of(input.kind(),Objects.toString(input.quantity(),""),Objects.toString(input.reversedEventId(),""),expected),input.reason(),() -> {
            var row = one("select balance,row_version from medicine_stock_lot where farm_id=? and id=? for update",farm,lot);
            long version = ((Number)row.get("row_version")).longValue();
            require(version==expected,412,"VERSION_MISMATCH");
            BigDecimal current = (BigDecimal)row.get("balance");
            BigDecimal delta;
            if (reversal) {
                var original = one("""
                    select e.kind,e.delta,e.version,exists(select from medicine_stock_event r
                       where r.reversed_event_id=e.id) as reversed
                    from medicine_stock_event e where e.farm_id=? and e.lot_id=? and e.id=?
                    """,farm,lot,input.reversedEventId());
                require(!"REVERSAL".equals(original.get("kind")) && !Boolean.TRUE.equals(original.get("reversed"))
                        && ((Number)original.get("version")).longValue()==version,
                        409,"STOCK_REVERSAL_CONFLICT");
                delta = ((BigDecimal)original.get("delta")).negate();
            } else if ("COUNT".equals(input.kind())) {
                delta = input.quantity().subtract(current);
            } else {
                delta = "ISSUE".equals(input.kind()) ? input.quantity().negate() : input.quantity();
            }
            BigDecimal balance = current.add(delta);
            require(balance.signum()>=0 && balance.compareTo(MAX)<=0,409,"INVALID_STOCK_BALANCE");
            return append(farm,lot,user.id(),input.kind(),delta,balance,version+1,input.reason(),input.reversedEventId());
        });
    }

    private UUID append(UUID farm, UUID lot, UUID actor, String kind,
            BigDecimal delta, BigDecimal balance, long version, String reason, UUID reversed) {
        UUID event = db.queryForObject("""
            insert into medicine_stock_event(farm_id,lot_id,actor,kind,delta,balance,version,reason,reversed_event_id)
            values (?,?,?,?,?,?,?,?,?) returning id
            """,UUID.class,farm,lot,actor,kind,delta,balance,version,reason,reversed);
        require(db.update("""
            update medicine_stock_lot set balance=?,row_version=? where farm_id=? and id=? and row_version=?
            """,balance,version,farm,lot,version-1)==1,412,"VERSION_MISMATCH");
        return event;
    }
}