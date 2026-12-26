package com.linyi.pighealth.system.service;

import com.linyi.pighealth.system.dto.InboxRequests.Duty;
import com.linyi.pighealth.system.dto.InboxRequests.Query;

import com.linyi.pighealth.system.security.Access;

import static com.linyi.pighealth.system.exception.ApiError.*;

import com.linyi.pighealth.system.mapper.InboxServiceMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.*;

@Service
@Transactional
public class InboxService {
    private final Access access;
    private final InboxServiceMapper mapper;

    public InboxService(Access access, InboxServiceMapper mapper) {
        this.access = access;
        this.mapper = mapper;
    }

    public record Viewer(Access.User user, UUID farm, String space, boolean manager) {}

    public record FarmInbox(Access.Scope scope, Object tasks) {}

    // Keep the caller's dashboard transaction and its locks. No client-supplied
    // scope or permissions enter the pending-list projection.
    @Transactional(propagation = Propagation.MANDATORY)
    public FarmInbox dashboard(UUID farm) {
        var scope = access.farm(farm, false);
        var viewer = new Viewer(scope.user(), farm, "FARM", scope.manager());
        return new FarmInbox(scope, list(viewer, false, null, new Query("PENDING", null, null, 8)));
    }

    private Viewer viewer(UUID farm, String space, boolean exclusiveFarm) {
        if (farm != null) {
            var scope = access.farm(farm, exclusiveFarm);
            return new Viewer(scope.user(), farm, "FARM", scope.manager());
        }
        if ("platform".equals(space)) return new Viewer(access.platform(), null, "PLATFORM", false);
        return new Viewer(access.user(), null, "PERSONAL", false);
    }

    // Every read including deep links and badges re-evaluates the current grant.
    public boolean canRemind(UUID actor, UUID notification) {
        var rows = mapper.findReminderScope(actor, notification);
        if (rows.isEmpty()) return false;
        var row = rows.getFirst();
        return Boolean.TRUE.equals(mapper.canRemind(actor, (UUID) row.get("farm_id"),
                (String) row.get("space"), (boolean) row.get("manager"), notification));
    }

    public Object counts(UUID farm, String space) {
        Viewer v = viewer(farm, space, false);
        return mapper.counts(v.user().id(), v.farm(), v.space(), v.manager());
    }

    public Object list(UUID farm, String space, boolean messages, UUID id, Query query) {
        return list(viewer(farm, space, false), messages, id, query);
    }

    private Object list(Viewer v, boolean messages, UUID id, Query query) {
        if (id != null) {
            var rows = mapper.findVisible(v.user().id(), v.farm(), v.space(), v.manager(), messages, id, null, 1);
            require(!rows.isEmpty(), 404, "NOT_FOUND");
            return rows.getFirst();
        }
        int limit = query.limit() == null ? 20 : query.limit();
        require(limit > 0 && limit <= 100, 400, "INVALID_REQUEST");
        if ("READ".equals(query.status()) || "UNREAD".equals(query.status()))
            require(messages, 400, "INVALID_REQUEST");
        return HistoryService.page(mapper.findVisible(v.user().id(), v.farm(), v.space(), v.manager(),
                messages, null, query, limit + 1), limit);
    }

    public void read(UUID farm, String space, UUID id) {
        // UPDATE locks the recipient's notification. A shared farm lock still excludes
        // reassignment and grant changes. PUT keeps the exclusive device-session lock.
        var v = viewer(farm, space, false);
        require(mapper.markRead(v.user().id(), v.farm(), v.space(), v.manager(), id) == 1, 404, "NOT_FOUND");
    }

    public Object successors(UUID farm, UUID work) {
        var scope = access.farm(farm, false);
        scope.manage();
        return mapper.findSuccessors(farm, work, scope.user().id());
    }

    private void handover(UUID farm, UUID work, UUID id, UUID vet, UUID manager, String reason) {
        require(
                !vet.equals(manager)
                        && mapper.insertCaseHandover(manager, reason, id, farm, work, vet)
                                == 1,
                409,
                "CASE_HANDOVER_UNAVAILABLE");
        completeHandover(id, vet);
    }

    void completeHandover(UUID id, UUID vet) {
        mapper.transferCaseOwner(vet, id);
        mapper.revokeConsultations(id);
        mapper.cancelConsultationWork(id);
        mapper.pausePlans(id);
        mapper.pauseExecutionTasks(id);
        mapper.cancelExecutionWork(id);
    }

    public Object candidates(UUID farm) {
        access.farm(farm, false).manage();
        return mapper.findCandidates(farm);
    }

    private UUID eligible(UUID farm, UUID member, String role, UUID pen) {
        var result =
                mapper.findEligible(farm, member, role, pen);
        require(!result.isEmpty(), 422, "INELIGIBLE_MEMBER");
        return result.getFirst();
    }

    public UUID create(UUID farm, Duty body) {
        var scope = access.farm(farm, true);
        scope.manage();
        return access.command(
                scope.user(),
                farm,
                body,
                null,
                () -> {
                    require(
                            body.dueAt() != null && body.dueAt().isAfter(OffsetDateTime.now()),
                            422,
                            "INVALID_DEADLINE");
                    require(
                            "NORMAL".equals(body.priority()) || "URGENT".equals(body.priority()),
                            422,
                            "DOMAIN_VALIDATION");
                    UUID who = eligible(farm, body.memberId(), body.role(), body.penId());
                    return mapper.insertDuty(farm, field(body.title(), 100), who, body.role(), body.penId(), body.priority(), body.dueAt());
                });
    }

    public UUID change(UUID farm, UUID id, String action, Duty body) {
        // Completion only closes the assigned DUTY. Lock the work row before
        // reading its version. All manager transitions still exclude farm readers.
        boolean complete = action.equals("complete");
        Viewer v = viewer(farm, null, !complete);
        if (!complete) require(v.manager(), 403, "ACTION_FORBIDDEN");
        var rows = mapper.lockVisibleDuty(v.user().id(), v.farm(), v.space(), v.manager(),
                action.equals("reassign"), id);
        require(!rows.isEmpty(), 404, "NOT_FOUND");
        var row = rows.getFirst();
        if (complete)
            require(v.user().id().equals(row.get("assignee")), 403, "ACTION_FORBIDDEN");
        return access.command(
                v.user(),
                farm,
                body,
                field(body.reason(), 240),
                () -> {
                    require(
                            (long) row.get("row_version") == access.version(),
                            412,
                            "VERSION_MISMATCH");
                    require("OPEN".equals(row.get("status")), 409, "WORK_CLOSED");
                    if (action.equals("reassign")) {
                        UUID who =
                                eligible(
                                        farm,
                                        body.memberId(),
                                        (String) row.get("role"),
                                        (UUID) row.get("pen_id"));
                        require(!who.equals(row.get("assignee")), 409, "SAME_MEMBER");
                        if ("CASE".equals(row.get("kind"))) {
                            handover(
                                    farm,
                                    id,
                                    (UUID) row.get("source_id"),
                                    who,
                                    v.user().id(),
                                    body.reason());
                        }
                        mapper.reassignDuty(who, id);
                    } else {
                        mapper.closeDuty(complete ? "DONE" : "CANCELLED", body.reason(), id);
                    }
                    return id;
                });
    }
}
