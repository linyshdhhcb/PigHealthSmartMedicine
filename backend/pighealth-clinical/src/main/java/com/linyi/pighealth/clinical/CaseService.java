package com.linyi.pighealth.clinical;

import static com.linyi.pighealth.system.ApiError.*;

import com.linyi.pighealth.system.Access;
import com.linyi.pighealth.system.ApiError;

import com.linyi.pighealth.clinical.mapper.CaseServiceMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.*;

@Service
@Transactional
public class CaseService {
    record Step(UUID memberId, String body, String feedbackRequired, OffsetDateTime dueAt) {}

    record Input(
            UUID memberId,
            UUID consultationId,
            String kind,
            String body,
            OffsetDateTime expiresAt,
            UUID incidentId,
            UUID targetPenId,
            Long locationVersion,
            String feedbackRequired,
            OffsetDateTime dueAt,
            OffsetDateTime followUpDueAt,
            String reason,
            Long caseVersion,
            List<Step> additionalTasks) {}

    private final CaseServiceMapper mapper;
    private final Access access;

    CaseService(CaseServiceMapper mapper, Access access) {
        this.mapper = mapper;
        this.access = access;
    }

    private Map<String,Object> oneRows(List<Map<String,Object>> rows) {
        return rows.stream().findFirst().orElseThrow(() -> new ApiError(404, "NOT_FOUND"));
    }

    public Object list(UUID farm) {
        return mapper.findCases(access.farm(farm, false).user().id(), farm);
    }

    public Object ownerAccess(UUID farm, UUID id) {
        var actor = access.farm(farm, false).user().id();
        return oneRows(mapper.findOwnerAccess(farm, id, actor));
    }

    public Object consultationAccess(UUID farm, UUID id, UUID invitation) {
        var actor = access.farm(farm, false).user().id();
        return oneRows(mapper.findConsultAccess(farm, id, invitation, actor));
    }

    public Object detail(UUID farm, UUID id) {
        var actor = access.farm(farm, false).user().id();
        var row = oneRows(mapper.findCaseDetail(actor, farm, id));
        boolean owner = (boolean) row.get("owner");
        row.put(
                "rounds",
                mapper.findRounds(id));
        row.put(
                "reviews",
                mapper.findReviews(id));
        if (owner)
            row.put(
                    "tasks",
                    mapper.findTasks(id));
        row.put(
                "sources",
                mapper.findSources(id));
        row.put(
                "files",
                mapper.findFiles(id));
        if (owner)
            row.put(
                    "animals",
                    mapper.findAnimals(actor, id, farm));
        row.put(
                "notes",
                mapper.findNotes(owner, actor, id));
        row.put(
                "consultations",
                mapper.findConsultations(id, owner, actor));
        var plans =
                mapper.findPlans(id, owner);
        var extra =
                mapper.findPlanSteps(id, owner)
                        .stream()
                        .collect(java.util.stream.Collectors.groupingBy(x -> x.get("planId")));
        for (var p : plans) p.put("additionalTasks", extra.getOrDefault(p.get("id"), List.of()));
        row.put("plans", plans);
        if (owner) {
            row.put(
                    "positions",
                    mapper.findPositions(id, actor));
        }
        if (owner)
            row.put(
                    "people",
                    mapper.findPeople(farm, actor, id));
        return row;
    }

    record Adoption(
            UUID messageId, List<String> selectedEvidence, String editedText, boolean confirmed) {}

    public UUID adopt(UUID farm, UUID id, Adoption input) {
        var u = access.farm(farm, true).user();
        return access.command(
                u,
                farm,
                input,
                null,
                () -> {
                    var row = oneRows(mapper.findCaseForAdoption(u.id(), farm, id));
                    require((boolean) row.get("owner"), 403, "ACTION_FORBIDDEN");
                    require(!"CLOSED".equals(row.get("phase")), 409, "CASE_CLOSED");
                    var keys = input.selectedEvidence();
                    require(
                            input.confirmed()
                                    && keys != null
                                    && keys.contains("D1")
                                    && keys.size() <= 6
                                    && new HashSet<>(keys).size() == keys.size(),
                            422,
                            "EVIDENCE_REQUIRED");
                    long version = access.version();
                    var source =
                            oneRows(mapper.findAdoptableSource(input.messageId(), id, (UUID) row.get("roundId"), u.id(), farm));
                    require(version == (long) source.get("case_version"), 412, "VERSION_MISMATCH");
                    mapper.lockCitationDocuments(input.messageId());
                    var allowed =
                            mapper.findVisibleCitations(u.sessionId(), u.id(), farm, u.contextVersion(), input.messageId());
                    require(
                            allowed.size()
                                            == mapper.countCitations(input.messageId())
                                    && keys.stream()
                                            .allMatch(k -> "D1".equals(k) || allowed.contains(k)),
                            409,
                            "EVIDENCE_CHANGED");
                    var mentions =
                            java.util.regex.Pattern.compile("\\[([KD]\\d+)\\]")
                                    .matcher(field(input.editedText(), 2000));
                    while (mentions.find())
                        require(keys.contains(mentions.group(1)), 422, "CITATION_NOT_SELECTED");
                    bump(id, version);
                    var note =
                            mapper.insertAiNote(farm, id, (UUID) row.get("roundId"), u.id(), field(input.editedText(), 2000));
                    return mapper.insertAdoption(farm, id, (UUID) row.get("roundId"), note, input.messageId(), keys.toArray(String[]::new), u.id());
                });
    }

    private void bump(UUID id, Long version) {
        require(
                mapper.bumpCaseVersion(id, version)
                        == 1,
                412,
                "VERSION_MISMATCH");
    }

    public UUID change(UUID farm, UUID id, String action, Input in) {
        var s = access.farm(farm, true);
        var actor = s.user().id();
        boolean opinion = action.equals("notes") && "OPINION".equals(in.kind());
        // Check the original invitation before looking up a command receipt, too.
        if (opinion)
            oneRows(mapper.findOriginalConsultation(farm, id, in.consultationId(), actor));
        return access.command(
                s.user(),
                farm,
                in,
                null,
                () -> {
                    var row = oneRows(mapper.findCaseForChange(actor, farm, id));
                    require(!"CLOSED".equals(row.get("phase")), 409, "CASE_CLOSED");
                    boolean owner = (boolean) row.get("owner");
                    require(
                            owner || action.equals("notes") && "OPINION".equals(in.kind()),
                            403,
                            "ACTION_FORBIDDEN");
                    UUID round = (UUID) row.get("roundId");
                    if (action.equals("plans")) return draft(farm, id, round, actor, in);
                    bump(id, access.version());
                    return switch (action) {
                        case "notes" -> {
                            require(
                                    List.of("FACT", "QUESTION", "CONFIRMATION", "OPINION")
                                                    .contains(field(in.kind(), 20))
                                            && owner != "OPINION".equals(in.kind()),
                                    422,
                                    "INVALID_KIND");
                            require(
                                    !opinion
                                            || in.consultationId()
                                                    .equals(row.get("consultationId")),
                                    404,
                                    "NOT_FOUND");
                            var note =
                                    mapper.insertNote(farm, id, round, in.kind(), actor, field(in.body(), 2000), opinion ? in.consultationId() : null);
                            if (!owner) {
                                mapper.completeConsultWork((UUID) row.get("consultationId"));
                                mapper.notifyCaseOpinion("OPINION_" + note, id);
                            }
                            yield note;
                        }
                        case "consultations" -> {
                            require(
                                    in.expiresAt() != null
                                            && in.expiresAt().isAfter(OffsetDateTime.now()),
                                    422,
                                    "INVALID_TIME");
                            var vet =
                                    oneRows(mapper.findConsultCandidate(farm, in.memberId(), actor))
                                            .get("account_id");
                            require(
                                    mapper.noActiveConsult(id, (UUID) vet),
                                    409,
                                    "ALREADY_INVITED");
                            UUID q =
                                    mapper.insertConsultation(farm, id, (UUID) vet, field(in.body(), 500), in.expiresAt());
                            require(
                                    mapper.insertConsultGrants(q, farm, (UUID) vet)
                                            > 0,
                                    409,
                                    "CHANGED");
                            mapper.insertConsultWork(farm, q, (UUID) vet, in.expiresAt());
                            yield q;
                        }
                        case "revoke" -> {
                            require(
                                    mapper.revokeConsult(in.consultationId(), id)
                                            == 1,
                                    404,
                                    "NOT_FOUND");
                            mapper.cancelConsultWork(in.consultationId());
                            yield in.consultationId();
                        }
                        default -> throw new ApiError(400, "INVALID_REQUEST");
                    };
                });
    }

    private UUID draft(UUID farm, UUID id, UUID round, UUID actor, Input in) {
        require(
                in.dueAt() != null
                        && in.followUpDueAt() != null
                        && in.dueAt().isAfter(OffsetDateTime.now())
                        && in.followUpDueAt().isAfter(in.dueAt()),
                422,
                "INVALID_TIME");
        var source =
                oneRows(mapper.findPlanSource(id, actor, in.incidentId(), in.targetPenId(), in.locationVersion()));
        Object worker =
                in.memberId() == null
                        ? null
                        : oneRows(mapper.findWorker(farm, (UUID) source.get("pen_id"), in.memberId()))
                                .get("account_id");
        List<Step> additional = in.additionalTasks() == null ? List.of() : in.additionalTasks();
        require(additional.size() <= 19, 422, "TOO_MANY_TASKS");
        var workers = new ArrayList<Object>();
        for (var step : additional) {
            require(
                    step != null
                            && step.dueAt() != null
                            && step.dueAt().isAfter(OffsetDateTime.now())
                            && step.dueAt().isBefore(in.followUpDueAt()),
                    422,
                    "INVALID_TIME");
            field(step.body(), 2000);
            field(step.feedbackRequired(), 500);
            workers.add(
                    step.memberId() == null
                            ? null
                            : oneRows(mapper.findAdditionalWorker(farm, (UUID) source.get("pen_id"), step.memberId()))
                                    .get("account_id"));
        }
        var confirmation =
                oneRows(mapper.findConfirmation(round)).get("id");
        bump(id, access.version());
        int revision =
                mapper.nextRevision(id);
        mapper.supersedeDraft(id);
        UUID plan =
                mapper.insertPlan(farm, id, round, revision, in.incidentId(), in.locationVersion(), (UUID) confirmation, field(in.body(), 2000), field(in.feedbackRequired(), 500), (UUID) worker, in.dueAt(), in.followUpDueAt(), revision > 1 ? field(in.reason(), 240) : null, (UUID) source.get("pen_id"), (String) source.get("snapshot"));
        mapper.insertFirstStep(plan);
        int ordinal = 1;
        for (var step : additional) {
            Object executor = workers.get(ordinal - 1);
            mapper.insertAdditionalStep(farm, plan, ++ordinal, field(step.body(), 2000), field(step.feedbackRequired(), 500), (UUID) executor, step.dueAt());
        }
        return plan;
    }

    public UUID transition(UUID farm, UUID plan, String action, Input in) {
        var s = access.farm(farm, true);
        var actor = s.user().id();
        return access.command(
                s.user(),
                farm,
                in,
                action.equals("pause") || action.equals("resume") || action.equals("discard")
                        ? field(in.reason(), 240)
                        : null,
                () -> {
                    var p =
                            oneRows(mapper.lockCarePlan(farm, plan, actor));
                    UUID id = (UUID) p.get("case_id");
                    require(
                            (long) p.get("row_version") == access.version(),
                            412,
                            "VERSION_MISMATCH");
                    bump(id, in.caseVersion());
                    if (action.equals("discard")) {
                        field(in.reason(), 240);
                        require(
                                mapper.discardDraft(plan)
                                        == 1,
                                409,
                                "INVALID_TRANSITION");
                        return plan;
                    }
                    boolean pause = action.equals("pause"), resume = action.equals("resume");
                    if (!pause) access.requireWeb(s.user());
                    require(
                            (pause ? "ACTIVE" : resume ? "PAUSED" : "DRAFT")
                                    .equals(p.get("status")),
                            409,
                            "INVALID_TRANSITION");
                    if (!pause) {
                        require(
                                mapper.checkPlan(plan, actor),
                                409,
                                "RECHECK_PLAN");
                    }
                    if (pause || resume) {
                        mapper.setPlanStatus(pause ? "PAUSED" : "ACTIVE", plan);
                        if (pause) stop(plan, false);
                        else {
                            mapper.resumeTasks(plan);
                            mapper.reopenTaskWork(plan);
                        }
                    } else {
                        var current =
                                mapper.findActivePlans(id);
                        require(
                                current.isEmpty() == action.equals("sign"),
                                409,
                                "INVALID_TRANSITION");
                        if (!current.isEmpty()) {
                            var previous = current.getFirst();
                            stop(previous, true);
                            mapper.supersedePrevious(previous);
                        }
                        mapper.signPlan(actor, plan);
                        mapper.insertTasksAndWork(plan, "方案执行 · " + p.get("case_no") + " V" + p.get("revision"), (UUID) p.get("pen_id"));
                    }
                    mapper.updateCaseWork((pause ? "方案暂停 · " : "病例复查 · ") + p.get("case_no"), (java.sql.Timestamp) p.get("follow_up_due_at"), id);
                    return plan;
                });
    }

    private void stop(UUID plan, boolean replace) {
        mapper.stopExecution(replace, plan);
        mapper.stopExecutionWork(plan);
    }
}
