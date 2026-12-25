package com.linyi.pighealth.health;

import static com.linyi.pighealth.system.ApiError.*;

import com.linyi.pighealth.system.Access.Scope;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.*;

@Service
@Transactional
public class IncidentService {
    record Report(
            UUID clientEventId,
            UUID batchId,
            UUID penId,
            UUID houseId,
            OffsetDateTime occurredAt,
            boolean countUnknown,
            Integer affectedCount,
            String discrepancy,
            String priority,
            String description,
            List<UUID> attachmentIds,
            boolean attachmentPending) {}

    record Change(
            UUID memberId,
            String reason,
            String description,
            List<UUID> attachmentIds,
            boolean attachmentPending) {}

    record Shift(UUID memberId, OffsetDateTime startsAt, OffsetDateTime endsAt) {}

    private final FieldStore store;
    private final EvidenceStore files;
    private final int urgentMinutes;
    private final int normalMinutes;

    IncidentService(
            FieldStore store,
            EvidenceStore files,
            @org.springframework.beans.factory.annotation.Value(
                            "${pighealth.incident.urgent-minutes:15}")
                    int urgent,
            @org.springframework.beans.factory.annotation.Value(
                            "${pighealth.incident.normal-minutes:120}")
                    int normal) {
        this.store = store;
        this.files = files;
        urgentMinutes = Math.max(1, urgent);
        normalMinutes = Math.max(1, normal);
    }

    // Use one authorization projection for collection, object, supplemental material and file
    // reads.
    static Map<String, Object> visible(FieldStore store, Scope s, UUID id, boolean privateData) {
        var row =
                store.one(store.incidentServiceMapper.findVisibleIncident(s.user().id(), s.farmId(), s.manager(), id));
        require(!privateData || (boolean) row.get("canRead"), 404, "NOT_FOUND");
        return row;
    }

    public Object list(UUID farm) {
        var s = store.access.farm(farm, false);
        return store.incidentServiceMapper.findIncidents(s.user().id(), farm, s.manager());
    }

    public Map<String, Object> detail(UUID farm, UUID id) {
        var s = store.access.farm(farm, false);
        var row = visible(store, s, id, false);
        if ((boolean) row.get("canRead")) {
            row.put(
                    "events",
                    store.incidentServiceMapper.findEvents((boolean) row.get("canTriage"), (boolean) row.get("mine"), farm, id));
            row.put(
                    "supplements",
                    store.incidentServiceMapper.findSupplements(farm, id));
            row.put(
                    "files",
                    store.incidentServiceMapper.findFiles(farm, id));
        }
        return row;
    }

    public Map<String, Object> report(UUID farm, Report body) {
        var s = store.access.farm(farm, true);
        store.area(s, body.penId(), null);
        UUID id =
                store.submit(
                        s, "INCIDENT", body.clientEventId(), body, () -> register(s, null, body));
        var result = visible(store, s, id, false);
        result.put("submissionKind", "INCIDENT");
        if (body.clientEventId() != null) result.put("clientEventId", body.clientEventId());
        return result;
    }

    UUID register(Scope s, UUID record, Report body) {
        require(body.occurredAt() != null, 422, "INVALID_TIME");
        var pos = store.position(s.farmId(), body.batchId(), body.penId(), body.occurredAt());
        require(pos.get("house_id").equals(body.houseId()), 404, "NOT_FOUND");
        require(
                body.countUnknown()
                        ? body.affectedCount() == null
                        : body.affectedCount() != null && body.affectedCount() > 0,
                422,
                "INVALID_COUNT");
        if (!body.countUnknown() && body.affectedCount() > (int) pos.get("head_count"))
            require(
                    body.discrepancy() != null && !body.discrepancy().isBlank(),
                    422,
                    "COUNT_EXPLANATION");
        boolean urgent = "HIGH".equals(body.priority());
        require(urgent || "NORMAL".equals(body.priority()), 422, "INVALID_PRIORITY");
        UUID id =
                store.incidentServiceMapper.insertIncident(s.farmId(), record, s.user().id(), body.batchId(), body.penId(), body.houseId(), store.encode(pos), body.occurredAt(), body.affectedCount(), body.countUnknown(), body.discrepancy(), body.priority(), field(body.description(), 2000), body.attachmentPending());
        files.bind(s, id, null, body.attachmentIds());
        store.incidentServiceMapper.insertIncidentWork(s.farmId(), id, "异常上报 · " + pos.get("batch_code"), body.penId(), urgent ? "URGENT" : "NORMAL", urgent ? urgentMinutes : normalMinutes);
        if (record != null) store.access.audit(s.user(), s.farmId(), "REPORT_INCIDENT", id, null);
        return id;
    }

    public UUID change(UUID farm, UUID id, String action, Change body) {
        var s = store.access.farm(farm, true);
        boolean assign = action.equals("assign");
        if (assign) s.manage();
        var row = visible(store, s, id, !assign);
        require(
                assign
                        || (boolean) row.get("canRespond")
                        || (boolean) row.get("mine")
                        || s.user().login().equals(row.get("vet")),
                403,
                "ACTION_FORBIDDEN");
        return store.access.command(
                s.user(),
                farm,
                store.encode(body),
                assign ? field(body.reason(), 240) : null,
                () -> {
                    long version = store.access.version();
                    UUID work = (UUID) row.get("workId");
                    if (assign)
                        require(
                                Set.of("WAITING", "UNASSIGNED").contains(row.get("status")),
                                409,
                                "INVALID_TRANSITION");
                    else if ("NEEDS_INFO".equals(row.get("status")))
                        require((boolean) row.get("canRespond"), 403, "ACTION_FORBIDDEN");
                    if (assign) {
                        UUID who =
                                store.candidate(
                                        farm, body.memberId(), (UUID) row.get("penId"), "VET");
                        require(
                                store.incidentServiceMapper.assignWork(who, work, version)
                                        == 1,
                                412,
                                "VERSION_MISMATCH");
                    } else {
                        require(
                                store.incidentServiceMapper.advanceWorkVersion(work, version)
                                        == 1,
                                412,
                                "VERSION_MISMATCH");
                        UUID supplement =
                                store.incidentServiceMapper.insertSupplement(farm, id, s.user().id(), field(body.description(), 2000));
                        files.bind(s, id, supplement, body.attachmentIds());
                        if ((boolean) row.get("mine"))
                            store.incidentServiceMapper.updatePendingAttachment(body.attachmentPending(), id);
                        store.incidentServiceMapper.notifySupplement("SUPPLEMENT_" + version, work);
                    }
                    return id;
                });
    }

    public Object shifts(UUID farm) {
        store.access.farm(farm, false).manage();
        return store.incidentServiceMapper.findShifts(farm);
    }

    public UUID schedule(UUID farm, Shift input) {
        var s = store.access.farm(farm, true);
        s.manage();
        return store.access.command(
                s.user(),
                farm,
                input,
                null,
                () -> {
                    require(
                            input.startsAt() != null
                                    && input.endsAt() != null
                                    && input.endsAt().isAfter(input.startsAt())
                                    && input.endsAt().isAfter(OffsetDateTime.now()),
                            422,
                            "INVALID_TIME");
                    store.one(store.incidentServiceMapper.findVetCandidate(farm, input.memberId()));
                    return store.incidentServiceMapper.insertShift(farm, input.memberId(), input.startsAt(), input.endsAt());
                });
    }

    public UUID cancel(UUID farm, UUID id, String reason) {
        var s = store.access.farm(farm, true);
        s.manage();
        return store.access.command(
                s.user(),
                farm,
                id,
                field(reason, 240),
                () -> {
                    require(
                            store.incidentServiceMapper.cancelShift(farm, id, store.access.version())
                                    == 1,
                            412,
                            "VERSION_MISMATCH");
                    return id;
                });
    }
}
