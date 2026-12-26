package com.linyi.pighealth.farm.service;

import static com.linyi.pighealth.system.exception.ApiError.*;
import com.linyi.pighealth.farm.dto.CorrectionRequest;
import com.linyi.pighealth.farm.mapper.FarmCorrectionMapper;
import com.linyi.pighealth.farm.mapper.FarmCorrectionMapper.*;
import com.linyi.pighealth.farm.vo.CorrectionView;
import com.linyi.pighealth.system.security.Access;
import java.math.BigDecimal;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class FarmCorrectionService {
    private final Access access;
    private final FarmCorrectionMapper mapper;

    public FarmCorrectionService(Access access, FarmCorrectionMapper mapper) {
        this.access = access;
        this.mapper = mapper;
    }

    private Access.User authorize(UUID farm, String kind, boolean write) {
        var scope = access.farm(farm, write);
        access.requireWeb(scope.user());
        if (!"CASE".equals(kind)) scope.manage();
        return scope.user();
    }

    public CorrectionView history(UUID farm, String kind, UUID target) {
        var user = authorize(farm, kind, false);
        var scope = new Scope(farm, kind, target, user.id());
        var row = mapper.target(scope);
        require(row != null, 404, "NOT_FOUND");
        return new CorrectionView(row.currentValue(), row.rowVersion(), mapper.history(scope));
    }

    public UUID correct(UUID farm, String kind, UUID target, CorrectionRequest request) {
        var user = authorize(farm, kind, true);
        var scope = new Scope(farm, kind, target, user.id());
        // Revalidate the specific target even before looking up an idempotent receipt.
        var row = mapper.target(scope);
        require(row != null, 404, "NOT_FOUND");
        long version = access.version();
        String reason = field(request.reason(), 240);
        String value = replacement(kind, request.replacement());
        return access.command(user, farm, java.util.List.of(version, request), null, () -> {
            require(version == row.rowVersion(), 412, "VERSION_MISMATCH");
            require(!value.equals(row.currentValue()), 422, "DOMAIN_VALIDATION");
            var command = new Command(scope, row, value, reason);
            if (Set.of("HOUSE","PEN","TAG").contains(kind))
                require(!mapper.conflicts(command), 409, kind.equals("TAG") ? "TAG_EXISTS" : "DUPLICATE_SITE_NAME");
            require(mapper.updateOwner(command) == 1, 412, "VERSION_MISMATCH");
            return mapper.append(command);
        });
    }

    private static String replacement(String kind, String value) {
        String next = field(value, "TAG".equals(kind) ? 60 : 80);
        require(next.codePoints().noneMatch(Character::isISOControl), 422, "DOMAIN_VALIDATION");
        if ("CASE".equals(kind))
            require(Set.of("VOID","LINKED").contains(next), 422, "DOMAIN_VALIDATION");
        if ("WEIGHT".equals(kind)) {
            require(next.matches("[0-9]{1,5}([.][0-9]{1,3})?"), 422, "DOMAIN_VALIDATION");
            BigDecimal kg = new BigDecimal(next);
            require(kg.signum() > 0, 422, "DOMAIN_VALIDATION");
            return kg.setScale(3).toPlainString();
        }
        return next;
    }
}
