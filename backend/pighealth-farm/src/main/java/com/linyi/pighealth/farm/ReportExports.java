package com.linyi.pighealth.farm;

import static com.linyi.pighealth.system.ApiError.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.linyi.pighealth.system.*;

import org.springframework.http.*;
import com.linyi.pighealth.farm.mapper.ReportExportsMapper;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.*;

@RestController
@RequestMapping("/api/v1")
public class ReportExports {
    private final org.springframework.transaction.support.TransactionTemplate tx;
    private final ReportExportsMapper persistence;
    private final Access access;
    private final ReportFiles files;
    private final DashboardService dashboard;
    private final ObjectMapper mapper;

    ReportExports(
            ReportExportsMapper persistence,
            Access access,
            ReportFiles files,
            DashboardService dashboard,
            ObjectMapper mapper,
            HistoryService history,
            org.springframework.transaction.PlatformTransactionManager manager) {
        this.tx = new org.springframework.transaction.support.TransactionTemplate(manager);
        this.history = history;
        this.persistence = persistence;
        this.access = access;
        this.files = files;
        this.dashboard = dashboard;
        this.mapper = mapper;
    }

    record Permit(UUID grantId, UUID permissionId, boolean enable, String reason) {}

    @GetMapping("/platform/report-permissions")
    @Transactional
    public Object permissions() {
        access.platform();
        return persistence.findPermissions();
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
                            persistence.lockGrant(in.grantId);
                    require(!rows.isEmpty(), 404, "NOT_FOUND");
                    require(
                            !u.id().equals(rows.getFirst().get("actor")) || !in.enable,
                            403,
                            "SELF_GRANT");
                    if (in.enable) {
                        require(in.permissionId == null, 400, "INVALID_REQUEST");
                        var ids =
                                persistence.insertPermission(in.grantId, u.id());
                        require(!ids.isEmpty(), 409, "PERMISSION_CHANGED");
                        return ids.getFirst();
                    }
                    require(
                            persistence.revokePermission(in.grantId, in.permissionId)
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
                persistence.lockAllowedPermission(farm, u.id());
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
                        || !persistence.findEnabledPermission(farm, u.id())
                                .isEmpty();
        return Map.of(
                "enabled",
                enabled,
                "items",
                persistence.findExports(u.id(), farm));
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
                    return persistence.insertExport(u.id(), farm, permission, json);
                });
    }

    private Request lock(UUID farm, Access.User u, UUID id, String state) {
        var permission = allowed(farm, u);
        var rows =
                persistence.lockExport(id, u.id(), farm, permission, state);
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
                            if (!persistence.findReadyExport(id, user.id())
                                    .isEmpty()) {
                                lock(farm, user, id, "READY");
                                access.command(user, farm, id, "生成脱敏导出", () -> id);
                                return null;
                            }
                            var input = lock(farm, user, id, "PENDING");
                            var object =
                                    persistence.insertExportObject(id);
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
                                        persistence.publishExportObject(ReportFiles.digest(attempt.content()), attempt.content().length, attempt.object(), id)
                                                == 1,
                                        409,
                                        "EXPORT_UNAVAILABLE");
                                persistence.markExportReady(id);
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
                            var row = org.springframework.dao.support.DataAccessUtils.requiredSingleResult(
                                    persistence.findExportObject(id));
                            return new Artifact((UUID) row.get("id"), ((Number) row.get("size_bytes")).intValue(),
                                    (String) row.get("digest"));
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
