package com.linyi.pighealth.clinical.service.impl;

import com.linyi.pighealth.clinical.service.TriageService;


import com.linyi.pighealth.clinical.dto.TriageRequests.Decision;

import static com.linyi.pighealth.system.exception.ApiError.*;

import com.linyi.pighealth.system.security.Access;
import com.linyi.pighealth.system.exception.ApiError;

import com.linyi.pighealth.clinical.mapper.TriageServiceMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

@Service
@Transactional
public class TriageServiceImpl implements TriageService {

    private final Access access;
    private final TriageServiceMapper mapper;

    public TriageServiceImpl(Access access, TriageServiceMapper mapper) {
        this.access = access;
        this.mapper = mapper;
    }

    @Override
    public Object cases(UUID farm) {
        var user = access.farm(farm, false).user().id();
        return mapper.findOpenCases(farm, user);
    }

    private UUID lookupRows(List<UUID> rows) {
        return rows.stream().findFirst()
                .orElseThrow(() -> new ApiError(404, "NOT_FOUND"));
    }

    @Override
    public UUID apply(UUID farm, UUID id, String action, Decision body) {
        var s = access.farm(farm, true);
        var actor = s.user().id();
        if (action.equals("info-reassign")) s.manage();
        if (!action.equals("claim")) field(body.reason(), 240);
        // Clinical free text belongs only in the restricted event history.
        return access.command(
                s.user(),
                farm,
                body,
                null,
                () -> {
                    // Read the joined views in a fresh statement after waiting for the winner.
                    lookupRows(mapper.lockIncidentWork(farm, id));
                    var t =
                            mapper.findTriageSource(farm, id)
                                    .stream()
                                    .findFirst()
                                    .orElseThrow(() -> new ApiError(404, "NOT_FOUND"));
                    UUID reporter = (UUID) t.get("reporter"), pen = (UUID) t.get("pen_id");
                    if (action.equals("claim")
                            && t.get("assignee") != null
                            && !actor.equals(t.get("assignee"))) {
                        var winner =
                                mapper.findConflictWinner(farm, pen, (UUID) t.get("assignee"), (UUID) t.get("work_id"), actor, (long) t.get("row_version") - 1);
                        if (!winner.isEmpty()
                                && access.version() == (long) t.get("row_version") - 1)
                            throw new ApiError.ClaimConflict(winner.getFirst());
                    }
                    if (action.equals("request-review")) {
                        require(actor.equals(reporter), 404, "NOT_FOUND");
                        if (!s.manager())
                            lookupRows(mapper.findDutyActor(farm, pen, actor));
                    } else if (!action.equals("info-reassign")) {
                        lookupRows(mapper.findTriageActor(farm, id, actor));
                        // On-call candidates may claim shared work. Only its assignee may return it.
                        if (action.equals("transfer"))
                            require(actor.equals(t.get("assignee")), 403, "ACTION_FORBIDDEN");
                    }
                    require(
                            (long) t.get("row_version") == access.version(),
                            412,
                            "VERSION_MISMATCH");
                    String stage = (String) t.get("progress");
                    String next =
                            switch (action) {
                                case "claim" -> transition(stage, "IN_TRIAGE", "WAITING");
                                case "transfer" ->
                                        transition(
                                                stage,
                                                "WAITING",
                                                "WAITING",
                                                "IN_TRIAGE",
                                                "REVIEW",
                                                "NEEDS_INFO");
                                case "request-info" -> transition(stage, "NEEDS_INFO", "IN_TRIAGE");
                                case "info-reassign" ->
                                        transition(stage, "NEEDS_INFO", "NEEDS_INFO");
                                case "request-review" -> transition(stage, "REVIEW", "CLOSED");
                                case "reopen" -> transition(stage, "IN_TRIAGE", "REVIEW");
                                case "close" -> transition(stage, "CLOSED", "IN_TRIAGE", "REVIEW");
                                case "link" -> transition(stage, "DUPLICATE", "IN_TRIAGE");
                                case "open-case" -> transition(stage, "IN_CASE", "IN_TRIAGE");
                                default -> throw new ApiError(400, "INVALID_REQUEST");
                            };
                    if (next.equals("NEEDS_INFO")) request(farm, id, pen, reporter, action, body);
                    if (next.equals("IN_CASE")) open(farm, id, actor, body.caseId());
                    UUID target = null;
                    if (next.equals("DUPLICATE")) {
                        target =
                                lookupRows(mapper.findDuplicateTarget(farm, body.targetIncidentId(), actor, id));
                        require(
                                mapper.hasNoDuplicates(id),
                                409,
                                "HAS_DUPLICATES");
                    }
                    boolean done = Set.of("DUPLICATE", "CLOSED", "IN_CASE").contains(next);
                    mapper.transitionIncident(next, target, next.equals("CLOSED") ? field(body.feedback(), 500) : null, action.equals("claim"), done, id);
                    boolean transfer = action.equals("transfer");
                    if (transfer)
                        mapper.cancelInfoWork(id);
                    boolean route =
                            transfer || action.equals("claim") || action.equals("request-review");
                    mapper.routeWork(done ? "DONE" : "OPEN", done, transfer ? null : action.equals("claim") ? actor : (UUID) t.get("assignee"), transfer ? "MANAGER" : null, route ? 1 : 0, (UUID) t.get("work_id"));
                    mapper.insertEvent(farm, id, actor, action.toUpperCase(Locale.ROOT).replace('-', '_'), action.equals("claim") ? null : body.reason(), next.equals("CLOSED") ? body.feedback() : null);
                    return id;
                });
    }

    private String transition(String stage, String next, String... allowed) {
        require(Arrays.asList(allowed).contains(stage), 409, "INVALID_TRANSITION");
        return next;
    }

    private void request(
            UUID farm, UUID id, UUID pen, UUID reporter, String action, Decision body) {
        boolean replace = action.equals("info-reassign");
        var candidates =
                mapper.findReplyCandidates(farm, pen, replace, body.memberId(), reporter);
        require(!replace || !candidates.isEmpty(), 422, "INVALID_ASSIGNEE");
        Object who = candidates.isEmpty() ? null : candidates.getFirst().get("account_id");
        if (who == null
                && mapper.isSupervisor(farm, reporter)) who = reporter;
        mapper.createInfoWork((UUID) who, who == null ? "MANAGER" : null, candidates.isEmpty() ? "WORKER" : (String) candidates.getFirst().get("role"), pen, id);
    }

    private void open(UUID farm, UUID id, UUID actor, UUID existing) {
        UUID key;
        if (existing == null) {
            key =
                    mapper.insertCase(farm, actor);
            UUID round =
                    mapper.insertRound(farm, key);
            mapper.setRound(round, key);
        } else {
            key =
                    lookupRows(mapper.findOwnedOpenCase(farm, existing, actor));
            mapper.touchCase(key);
        }
        mapper.insertCaseIncident(farm, key, id);
    }
}
