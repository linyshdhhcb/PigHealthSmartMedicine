package com.linyi.pighealth.farm.service;

import static com.linyi.pighealth.system.exception.ApiError.require;
import com.linyi.pighealth.farm.dto.SensorRequests.*;
import com.linyi.pighealth.farm.mapper.SensorMapper;
import com.linyi.pighealth.farm.vo.SensorView;
import com.linyi.pighealth.system.security.Access;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.*;

@Service
@Transactional
public class SensorService {
    private final SensorMapper mapper;
    private final Access access;
    public SensorService(SensorMapper mapper, Access access) {
        this.mapper = mapper;
        this.access = access;
    }

    private Access.Scope manager(UUID farm, boolean write) {
        var scope = access.farm(farm, write);
        scope.manage();
        access.requireWeb(scope.user());
        return scope;
    }

    public List<SensorView> list(UUID farm) {
        manager(farm, false);
        return mapper.list(farm);
    }

    public UUID register(UUID farm, Register input) {
        var actor = manager(farm, true).user();
        require(input.code() != null && input.code().matches("[A-Za-z0-9._-]{1,64}")
                && input.penId() != null && input.maxAge() != null
                && input.maxAge() >= 1 && input.maxAge() <= 1440
                && ("TEMPERATURE".equals(input.metric()) || "HUMIDITY".equals(input.metric())),
                422, "INVALID_REQUEST");
        return access.command(actor, farm, input, null, () -> {
            UUID id = mapper.register(farm, input);
            require(id != null, 409, "SENSOR_CONFLICT");
            return id;
        });
    }

    public UUID recordSample(UUID farm, UUID id, Import input) {
        var actor = manager(farm, true).user();
        var reading = input.reading();
        require(input.sampledAt() != null && !input.sampledAt().isAfter(OffsetDateTime.now())
                && reading != null && reading.scale() <= 3 && reading.abs().compareTo(BigDecimal.valueOf(1000000)) < 0
                && ("VALID".equals(input.quality()) || "SUSPECT".equals(input.quality())),
                422, "INVALID_REQUEST");
        return access.command(actor, farm, input, null, () -> {
            String metric = mapper.metric(farm, id);
            require(metric != null, 404, "NOT_FOUND");
            if ("HUMIDITY".equals(metric))
                require(reading.signum() >= 0 && reading.compareTo(BigDecimal.valueOf(100)) <= 0, 422, "INVALID_REQUEST");
            UUID result = mapper.recordSample(farm, id, actor.id(), input);
            require(result != null, 409, "SAMPLE_EXISTS");
            return result;
        });
    }
}
