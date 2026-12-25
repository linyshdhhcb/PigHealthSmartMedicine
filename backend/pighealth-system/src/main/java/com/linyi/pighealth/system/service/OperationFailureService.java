package com.linyi.pighealth.system.service;

import com.linyi.pighealth.system.exception.ApiError;
import com.linyi.pighealth.system.integration.ReminderGateway;
import com.linyi.pighealth.system.integration.ReminderEmailGateway;
import com.linyi.pighealth.system.security.Access;

import static com.linyi.pighealth.system.exception.ApiError.*;

import com.linyi.pighealth.system.mapper.OperationFailuresMapper;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

@org.springframework.stereotype.Service
@Transactional
public class OperationFailureService {
    private final OperationFailuresMapper mapper;
    private final Access access;
    private final ReminderGateway gateway;
    private final ReminderEmailGateway email;

    public OperationFailureService(OperationFailuresMapper mapper, Access access, ReminderGateway gateway, ReminderEmailGateway email) {
        this.mapper = mapper;
        this.access = access;
        this.gateway = gateway;
        this.email = email;
    }

    public Object failures(
            String kind,
            UUID id,
            int page) {
        var user = access.platform();
        require(page > 0 && page <= 1000000, 422, "INVALID_PAGE");
        int offset = (page - 1) * 20;
        var items =
                switch (kind) {
                    case "DOCUMENT" -> mapper.findDocumentFailures(id, offset);
                    case "REMINDER" ->
                            mapper.findReminderFailures(gateway.configured(), email.configured(), id, offset);
                    default -> throw new ApiError(400, "INVALID_REQUEST");
                };
        access.audit(user, null, "READ_FAILURES", id, kind);
        return Map.of("items", items.stream().limit(20).toList(), "hasMore", items.size() > 20);
    }
}
