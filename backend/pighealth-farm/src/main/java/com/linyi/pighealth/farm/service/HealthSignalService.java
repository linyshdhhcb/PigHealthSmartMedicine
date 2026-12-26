package com.linyi.pighealth.farm.service;

import static com.linyi.pighealth.system.exception.ApiError.*;
import com.linyi.pighealth.farm.dto.HealthSignalRequests.*;
import com.linyi.pighealth.farm.mapper.HealthSignalMapper;
import com.linyi.pighealth.farm.vo.HealthSignalBoard;
import com.linyi.pighealth.system.security.Access;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.*;

@Service
@Transactional
public class HealthSignalService {
    private final HealthSignalMapper mapper;
    private final Access access;

    public HealthSignalService(HealthSignalMapper mapper, Access access) {
        this.mapper = mapper;
        this.access = access;
    }

    private Access.Scope manager(UUID farm, boolean write) {
        var scope = access.farm(farm, write);
        scope.manage();
        access.requireWeb(scope.user());
        return scope;
    }

    public HealthSignalBoard read(UUID farm) {
        manager(farm, false);
        var rule = mapper.settings(farm);
        return new HealthSignalBoard(rule == null ? new HealthSignalBoard.Settings(null, null, 0) : rule,
                mapper.entries(farm));
    }

    private boolean valid(Integer value) {
        return value == null || value >= 2 && value <= 10000;
    }

    public UUID configure(UUID farm, Rule rule) {
        var u = manager(farm, true).user();
        require(valid(rule.penLimit()) && valid(rule.crossLimit()), 422, "INVALID_REQUEST");
        require(rule.expectedVersion() == access.version(), 412, "VERSION_MISMATCH");
        return access.command(u, farm, rule, null, () -> {
            require(mapper.configure(farm, rule) == 1, 412, "VERSION_MISMATCH");
            mapper.scan(farm);
            return farm;
        });
    }

    @Scheduled(fixedDelayString = "${pighealth.signals.interval-ms:60000}", initialDelay = 30000)
    public void scan() {
        mapper.scan(null);
    }

    public UUID resolve(UUID farm, UUID id, Decision decision) {
        var u = manager(farm, true).user();
        long version = access.version();
        String reason = field(decision.reason(), 200);
        String label = switch (field(decision.result(), 20)) {
            case "VERIFIED" -> "已核实";
            case "DISMISSED" -> "误报";
            default -> throw new com.linyi.pighealth.system.exception.ApiError(422, "INVALID_REQUEST");
        };
        return access.command(u, farm, decision, null, () -> {
            require(mapper.resolve(farm, id, version, label + " · " + reason) == 1, 412, "VERSION_MISMATCH");
            return id;
        });
    }
}
