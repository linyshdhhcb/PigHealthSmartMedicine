package com.linyi.pighealth.farm;

import static com.linyi.pighealth.system.ApiError.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.linyi.pighealth.system.*;

import org.springframework.http.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.*;

@RestController
@RequestMapping("/api/v1")
public class ReportExports {
    private final org.springframework.transaction.support.TransactionTemplate tx;
    private final JdbcTemplate db;
    private final Access access;
    private final ReportFiles files;
    private final DashboardService dashboard;
    private final ObjectMapper mapper;

    ReportExports(
            JdbcTemplate db,
            Access access,
            ReportFiles files,
            DashboardService dashboard,
            ObjectMapper mapper,
            HistoryService history,
            org.springframework.transaction.PlatformTransactionManager manager) {
        this.tx = new org.springframework.transaction.support.TransactionTemplate(manager);
        this.history = history;
        this.db = db;
        this.access = access;
        this.files = files;
        this.dashboard = dashboard;
        this.mapper = mapper;
    }

    record Permit(UUID grantId, UUID permissionId, boolean enable, String reason) {}

    private static final String MANAGERS =
            """
            from role_grant g join membership m on m.id=g.membership_id join account a on a.id=m.account_id
            join farm f on f.id=g.farm_id left join report_permission p on p.grant_id=g.id and p.revoked_at is null
            where g.role='FARM_MANAGER' and g.revoked_at is null and (g.valid_to is null or g.valid_to>clock_timestamp())
            and m.status='ACTIVE' and f.status='ACTIVE' and a.enabled
            """;

    @GetMapping("/platform/report-permissions")
    @Transactional
    public Object permissions() {
        access.platform();
        return db.queryForList(
                "select g.id as \"grantId\",p.id as \"permissionId\",f.name as"
                        + " farm,f.code,a.login_norm as login "
                        + MANAGERS
                        + " order by f.code,a.login_norm");
    }

    @PostMapping("/platform/report-permissions")
    @Transactional
    public UUID permission(@RequestBody Permit in) {
        var u = access.platform();
        return access.command(
                u,
                null,
                in,
                field(in.reason, 200),
                () -> {
                    var rows =
                            db.queryForList(
                                    "select p.id,a.id as actor "
                                            + MANAGERS
                                            + " and g.id=? for update of g",
                                    in.grantId);
                    require(!rows.isEmpty(), 404, "NOT_FOUND");
                    require(
                            !u.id().equals(rows.getFirst().get("actor")) || !in.enable,
                            403,
                            "SELF_GRANT");
                    if (in.enable) {
                        require(in.permissionId == null, 400, "INVALID_REQUEST");
                        var ids =
                                db.queryForList(
                                        "insert into report_permission(grant_id,granted_by)"
                                            + " values(?,?) on conflict do nothing returning id",
                                        UUID.class,
                                        in.grantId,
                                        u.id());
                        require(!ids.isEmpty(), 409, "PERMISSION_CHANGED");
                        return ids.getFirst();
                    }
                    require(
                            db.update(
                                            "update report_permission set"
                                                + " revoked_at=clock_timestamp() where grant_id=?"
                                                + " and id=? and revoked_at is null",
                                            in.grantId,
                                            in.permissionId)
                                    == 1,
                            409,
                            "PERMISSION_CHANGED");
                    return in.permissionId;
                });
    }

    private Access.User actor(UUID farm) {
        if (farm == null) return access.platform();
        var s = access.farm(farm, false);
        s.manage();
        access.requireWeb(s.user());
        return s.user();
    }

    private UUID allowed(UUID farm, Access.User u) {
        if (farm == null) return null;
        var ids =
                db.queryForList(
                        "select p.id from report_permission p join role_grant g on g.id=p.grant_id"
                            + " join membership m on m.id=g.membership_id where g.farm_id=? and"
                            + " m.account_id=? and m.status='ACTIVE' and g.role='FARM_MANAGER' and"
                            + " g.revoked_at is null and (g.valid_to is null or"
                            + " g.valid_to>clock_timestamp()) and p.revoked_at is null order by"
                            + " p.created_at limit 1 for share of g,m,p",
                        UUID.class,
                        farm,
                        u.id());
        require(!ids.isEmpty(), 403, "EXPORT_FORBIDDEN");
        return ids.getFirst();
    }

    record Request(DashboardService.Filter trends, HistoryService.Filter audit) {}

    private static final String FARM = "/farms/{farm}/exports", PLATFORM = "/platform/exports";

    @GetMapping({FARM, PLATFORM})
    @Transactional
    public Object list(@PathVariable(required = false) UUID farm) {
        var u = actor(farm);
        boolean enabled =
                farm == null
                        || !db.queryForList(
                                        "select p.id "
                                                + MANAGERS
                                                + " and f.id=? and a.id=? and p.id is not null",
                                        farm,
                                        u.id())
                                .isEmpty();
        return Map.of(
                "enabled",
                enabled,
                "items",
                db.queryForList(
                        "select id,state,created_at as \"createdAt\",expires_at as \"expiresAt\","
                            + " generated_at as \"generatedAt\" from report_export where actor=?"
                            + " and farm_id is not distinct from ?::uuid and"
                            + " expires_at>clock_timestamp() and state in ('PENDING','READY') order"
                            + " by created_at desc limit 20",
                        u.id(),
                        farm));
    }

    @PostMapping({FARM, PLATFORM})
    @Transactional
    public UUID submit(@PathVariable(required = false) UUID farm, @RequestBody Request input) {
        var u = actor(farm);
        var permission = allowed(farm, u);
        require(
                farm == null
                        ? input.audit != null && input.trends == null
                        : input.audit == null
                                && input.trends != null
                                && input.trends.from() != null
                                && input.trends.to() != null,
                400,
                "INVALID_REQUEST");
        return access.command(
                u,
                farm,
                input,
                "申请脱敏导出",
                () -> {
                    if (farm != null) dashboard.load(farm, input.trends, "trends", 1);
                    else
                        require(
                                input.audit.from() == null
                                        || input.audit.to() == null
                                        || input.audit.from().isBefore(input.audit.to()),
                                422,
                                "INVALID_PERIOD");
                    String json;
                    try {
                        json = mapper.writeValueAsString(input);
                    } catch (Exception e) {
                        throw new IllegalStateException(e);
                    }
                    return db.queryForObject(
                            "insert into report_export(actor,farm_id,permission_id,filters)"
                                    + " values(?,?,?,?::jsonb) returning id",
                            UUID.class,
                            u.id(),
                            farm,
                            permission,
                            json);
                });
    }

    private Request lock(UUID farm, Access.User u, UUID id, String state) {
        var permission = allowed(farm, u);
        var rows =
                db.queryForList(
                        "select filters::text from report_export where id=? and actor=? and farm_id"
                            + " is not distinct from ?::uuid and permission_id is not distinct from"
                            + " ?::uuid and state=? and expires_at>clock_timestamp() for update",
                        String.class,
                        id,
                        u.id(),
                        farm,
                        permission,
                        state);
        require(!rows.isEmpty(), 404, "EXPORT_UNAVAILABLE");
        try {
            return mapper.readValue(rows.getFirst(), Request.class);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private byte[] csv(UUID farm, Request input) {
        var out = new StringBuilder("\uFEFF");
        if (farm == null) {
            out.append("日期 UTC,结果,事件数\r\n");
            for (var row : history.summary(input.audit))
                out.append(row.get("day"))
                        .append(',')
                        .append(row.get("outcome"))
                        .append(',')
                        .append(row.get("total"))
                        .append("\r\n");
        } else {
            var result = (Map<?, ?>) dashboard.load(farm, input.trends, "trends", 1);
            out.append("场区当地日,到期巡检,按时完成,收到异常,已接诊,接诊中位秒,接诊P90秒,待复查,逾期复查\r\n");
            for (Object item : (List<?>) result.get("items")) {
                var row = (Map<?, ?>) item;
                var line = new StringJoiner(",");
                for (String field :
                        List.of(
                                "day",
                                "due",
                                "timely",
                                "received",
                                "accepted",
                                "median",
                                "p90",
                                "reviews",
                                "overdue")) line.add(Objects.toString(row.get(field), ""));
                out.append(line).append("\r\n");
            }
        }
        return out.toString().getBytes(StandardCharsets.UTF_8);
    }

    @PostMapping({FARM + "/{id}/generate", PLATFORM + "/{id}/generate"})
    public UUID generate(@PathVariable(required = false) UUID farm, @PathVariable UUID id) {
        record Attempt(UUID object, byte[] content) {}
        Attempt attempt =
                tx.execute(
                        status -> {
                            var user = actor(farm);
                            allowed(farm, user);
                            if (!db.queryForList(
                                            "select id from report_export where id=? and actor=?"
                                                    + " and state='READY'",
                                            id,
                                            user.id())
                                    .isEmpty()) {
                                lock(farm, user, id, "READY");
                                access.command(user, farm, id, "生成脱敏导出", () -> id);
                                return null;
                            }
                            var input = lock(farm, user, id, "PENDING");
                            var object =
                                    db.queryForObject(
                                            "insert into export_object(export_id) values(?)"
                                                    + " returning id",
                                            UUID.class,
                                            id);
                            return new Attempt(object, csv(farm, input));
                        });
        if (attempt == null) return id;
        files.put(attempt.object(), attempt.content());
        return tx.execute(
                status -> {
                    var user = actor(farm);
                    allowed(farm, user);
                    return access.command(
                            user,
                            farm,
                            id,
                            "生成脱敏导出",
                            () -> {
                                lock(farm, user, id, "PENDING");
                                require(
                                        db.update(
                                                        "update export_object set"
                                                            + " published=true,digest=?,size_bytes=?"
                                                            + " where id=? and export_id=?",
                                                        ReportFiles.digest(attempt.content()),
                                                        attempt.content().length,
                                                        attempt.object(),
                                                        id)
                                                == 1,
                                        409,
                                        "EXPORT_UNAVAILABLE");
                                db.update(
                                        "update report_export set"
                                            + " state='READY',generated_at=clock_timestamp() where"
                                            + " id=?",
                                        id);
                                return id;
                            });
                });
    }

    @GetMapping({FARM + "/{id}/content", PLATFORM + "/{id}/content"})
    public ResponseEntity<byte[]> download(
            @PathVariable(required = false) UUID farm, @PathVariable UUID id) {
        record Artifact(UUID id, int size, String digest) {}
        Artifact object =
                tx.execute(
                        status -> {
                            lock(farm, actor(farm), id, "READY");
                            return db.queryForObject(
                                    "select id,size_bytes,digest from export_object where"
                                        + " export_id=? and published",
                                    (rs, index) ->
                                            new Artifact(
                                                    rs.getObject(1, UUID.class),
                                                    rs.getInt(2),
                                                    rs.getString(3)),
                                    id);
                        });
        var bytes = files.read(object.id(), object.size(), object.digest());
        tx.executeWithoutResult(
                status -> {
                    var user = actor(farm);
                    lock(farm, user, id, "READY");
                    access.audit(user, farm, "EXPORT_DOWNLOAD", id, "下载脱敏报表");
                });
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .header("Content-Disposition", "attachment; filename=report-" + id + ".csv")
                .contentType(MediaType.parseMediaType("text/csv;charset=UTF-8"))
                .body(bytes);
    }

    private final HistoryService history;
}
