package com.linyi.pighealth.health.service;

import com.linyi.pighealth.system.security.Access;

import static com.linyi.pighealth.system.exception.ApiError.*;

import com.fasterxml.jackson.databind.ObjectMapper;

import com.linyi.pighealth.system.security.Access.Scope;

import com.linyi.pighealth.health.mapper.*;
import org.springframework.stereotype.Component;

import java.time.OffsetDateTime;
import java.util.*;
import java.util.function.Supplier;

@Component
public class FieldStore {
    final FieldStoreMapper mapper;
    final EvidenceStoreMapper evidenceStoreMapper;
    final IncidentServiceMapper incidentServiceMapper;
    final InspectionServiceMapper inspectionServiceMapper;
    final RecordServiceMapper recordServiceMapper;
    final Access access;
    final ObjectMapper json;

    public FieldStore(FieldStoreMapper mapper, EvidenceStoreMapper evidenceStoreMapper,
            IncidentServiceMapper incidentServiceMapper, InspectionServiceMapper inspectionServiceMapper,
            RecordServiceMapper recordServiceMapper, Access access, ObjectMapper json) {
        this.mapper = mapper;
        this.evidenceStoreMapper = evidenceStoreMapper;
        this.incidentServiceMapper = incidentServiceMapper;
        this.inspectionServiceMapper = inspectionServiceMapper;
        this.recordServiceMapper = recordServiceMapper;
        this.access = access;
        this.json = json;
    }

    public <T> T one(List<T> rows) {
        require(!rows.isEmpty(), 404, "NOT_FOUND");
        return rows.getFirst();
    }

    public UUID candidate(UUID farm, UUID member, UUID pen, String role) {
        return (UUID) one(mapper.findCandidate(farm, member, pen, role)).get("account_id");
    }

    public void area(Scope s, UUID pen, String role) {
        if (role == null && s.manager()) return;
        require(
                !mapper.findArea(s.farmId(), s.user().id(), pen, role)
                        .isEmpty(),
                404,
                "NOT_FOUND");
    }

    public Map<String, Object> position(UUID farm, UUID batch, UUID pen, OffsetDateTime observed) {
        var row = one(mapper.findPosition(farm,batch,pen));
        if (observed != null) {
            require(!observed.isAfter(OffsetDateTime.now()), 422, "INVALID_TIME");
            var intervals =
                    mapper.findObservedInterval(farm, batch, pen, observed);
            require(intervals.size() == 1, 422, "NO_STOCK_AT_TIME");
            // location_version guards the current task. The event identifies the observed balance.
            var interval = intervals.getFirst();
            row.put("head_count", interval.get("resulting_count"));
            row.put("stock_event_id", interval.get("event_id"));
        }
        return row;
    }

    public String encode(Object data) {
        return json.valueToTree(data).toString();
    }

    public UUID submit(Scope s, String kind, UUID clientId, Object body, Supplier<UUID> create) {
        String payload = kind + "|" + encode(body);
        return access.command(
                s.user(),
                s.farmId(),
                payload,
                null,
                () -> {
                    if (clientId == null) return create.get();
                    var prior =
                            mapper.findSubmission(payload, s.farmId(), s.user().id(), clientId);
                    if (!prior.isEmpty()) {
                        require((boolean) prior.getFirst().get("matches"), 409, "KEY_REUSED");
                        return (UUID) prior.getFirst().get("subject");
                    }
                    UUID id = create.get();
                    mapper.insertSubmission(s.farmId(), s.user().id(), clientId, payload, id);
                    return id;
                });
    }
}
