package com.linyi.pighealth.system;

import static com.linyi.pighealth.system.ApiError.*;

import com.linyi.pighealth.system.mapper.OperationFailuresMapper;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.util.*;

@RestController
@RequestMapping("/api/v1/platform/failures")
@Transactional
class OperationFailures {
    private final OperationFailuresMapper mapper;
    private final Access access;
    private final ReminderGateway gateway;

    OperationFailures(OperationFailuresMapper mapper, Access access, ReminderGateway gateway) {
        this.mapper = mapper;
        this.access = access;
        this.gateway = gateway;
    }

    @GetMapping
    public Object failures(
            @RequestParam String kind,
            @RequestParam(required = false) UUID id,
            @RequestParam(defaultValue = "1") int page) {
        var user = access.platform();
        require(page > 0 && page <= 1000000, 422, "INVALID_PAGE");
        int offset = (page - 1) * 20;
        var items =
                switch (kind) {
                    case "DOCUMENT" -> mapper.findDocumentFailures(id, offset);
                    case "REMINDER" ->
                            mapper.findReminderFailures(gateway.configured(), id, offset);
                    default -> throw new ApiError(400, "INVALID_REQUEST");
                };
        access.audit(user, null, "READ_FAILURES", id, kind);
        return Map.of("items", items.stream().limit(20).toList(), "hasMore", items.size() > 20);
    }
}
