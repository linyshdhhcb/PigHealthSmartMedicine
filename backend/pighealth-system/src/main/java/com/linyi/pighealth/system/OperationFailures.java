package com.linyi.pighealth.system;

import static com.linyi.pighealth.system.ApiError.*;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.util.*;

@RestController
@RequestMapping("/api/v1/platform/failures")
@Transactional
class OperationFailures {
    private final JdbcTemplate db;
    private final Access access;
    private final ReminderGateway gateway;

    OperationFailures(JdbcTemplate db, Access access, ReminderGateway gateway) {
        this.db = db;
        this.access = access;
        this.gateway = gateway;
    }

    private static final String DOCUMENTS =
            """
            select j.id,j.attempt,j.finished_at as "failedAt",j.row_version as "rowVersion",
            case when j.farm_id is null then 'PUBLIC' else 'PRIVATE' end as scope,
            case when j.error_code in ('STORAGE_OFFLINE','WORKER_LOST','TIMEOUT','PROCESS_FAILED','INVALID_ARTIFACT','DIGEST_MISMATCH','FARM_FROZEN')
            then j.error_code else 'OTHER' end as "errorCode",
            j.farm_id is null and j.error_code in ('STORAGE_OFFLINE','WORKER_LOST','TIMEOUT','PROCESS_FAILED') as retryable
            from index_job j where j.state='FAILED' and not exists(select from index_job newer where newer.revision_id=j.revision_id and newer.attempt>j.attempt)
            and (?::uuid is null or j.id=?)
            order by j.finished_at desc,j.id limit 21 offset ?
            """;
    private static final String REMINDERS =
            """
            select d.id,d.attempt,d.failed_at as "failedAt",
            case when d.last_error in ('TEMPORARY','NETWORK','INTERRUPTED','REJECTED','LEASE_LIMIT') then d.last_error else 'OTHER' end as "errorCode",
            ? and d.retries<3 and d.created_at>clock_timestamp()-interval '24 hours' as retryable
            from reminder_delivery d where d.state='FAILED' and (?::uuid is null or d.id=?)
            order by d.failed_at desc,d.id limit 21 offset ?
            """;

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
                    case "DOCUMENT" -> db.queryForList(DOCUMENTS, id, id, offset);
                    case "REMINDER" ->
                            db.queryForList(REMINDERS, gateway.configured(), id, id, offset);
                    default -> throw new ApiError(400, "INVALID_REQUEST");
                };
        access.audit(user, null, "READ_FAILURES", id, kind);
        return Map.of("items", items.stream().limit(20).toList(), "hasMore", items.size() > 20);
    }
}
