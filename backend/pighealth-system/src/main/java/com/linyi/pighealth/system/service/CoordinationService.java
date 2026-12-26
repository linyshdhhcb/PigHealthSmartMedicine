package com.linyi.pighealth.system.service;

import com.linyi.pighealth.system.dto.CoordinationRequest;
import com.linyi.pighealth.system.mapper.CoordinationMapper;
import com.linyi.pighealth.system.mapper.InboxServiceMapper;
import com.linyi.pighealth.system.security.Access;
import com.linyi.pighealth.system.vo.CoordinationViews.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

import static com.linyi.pighealth.system.exception.ApiError.require;
import static com.linyi.pighealth.system.exception.ApiError.field;

@Service
@Transactional
public class CoordinationService {
    private final Access access;
    private final CoordinationMapper db;
    private final GovernanceService governance;
    private final InboxService inbox;
    private final InboxServiceMapper items;

    public CoordinationService(Access access, CoordinationMapper db, GovernanceService governance,
                               InboxService inbox, InboxServiceMapper items) {
        this.access = access;
        this.db = db;
        this.governance = governance;
        this.inbox = inbox;
        this.items = items;
    }

    public List<Managed> managed() {
        var user = access.current();
        access.requireWeb(user);
        return db.managedFarms(user.id(), user.spaceId());
    }

    public List<Change> changes(boolean platform) {
        var user = platform ? access.platform() : access.current();
        access.requireWeb(user);
        return db.changes(user.id(), platform, user.spaceId());
    }

    // Personal space remains available to the current manager while a farm is frozen.
    public UUID request(UUID farm, String action, CoordinationRequest body) {
        var user = access.current();
        access.requireWeb(user);
        require(user.spaceId() == null || farm.equals(user.spaceId()), 404, "NOT_FOUND");
        require(!db.managed(farm, user.id()).isEmpty(), 404, "NOT_FOUND");
        return access.command(user, farm, body, field(body.reason(), 240), () -> {
            db.expireChanges(farm);
            UUID id = db.requestChange(farm, user.id(), body.reason().trim(), action.equals("freeze"));
            require(id != null, 409, "CHANGE_PENDING");
            return id;
        });
    }

    public UUID decide(UUID id, boolean approve, CoordinationRequest body) {
        var user = access.platform();
        return access.command(user, null, body, field(body.reason(), 240), () -> {
            long version = access.version();
            var farm = db.decide(id, user.id(), approve, body.reason().trim(), version);
            require(farm != null, 409, "CHANGE_UNAVAILABLE");
            if (approve) governance.transition(farm, db.freezing(id), version);
            require(db.deliverReceipt(id) == 1, 409, "CHANGE_UNAVAILABLE");
            return id;
        });
    }

    public List<Impact> impact(UUID farm, UUID member) {
        var scope = access.farm(farm, false);
        scope.manage();
        access.requireWeb(scope.user());
        return db.impact(farm, member);
    }

    public List<Step> steps(UUID farm, UUID id) {
        // Reuse the source work visibility check before projecting the limited history.
        inbox.list(farm, null, false, id, null);
        return db.steps(farm, id);
    }

    public List<Transfer> transfers(UUID farm) {
        var scope = access.farm(farm, false);
        return db.transfers(farm, scope.user().id(), scope.manager());
    }

    public UUID initiate(UUID farm, UUID id, String action, CoordinationRequest body) {
        var scope = access.farm(farm, true);
        scope.manage();
        var user = scope.user();
        access.requireWeb(user);
        return access.command(user, farm, body, field(body.reason(), 240), () -> {
            Work work = db.lockWork(farm, id);
            require(work != null, 404, "NOT_FOUND");
            require(work.version() == access.version(), 412, "VERSION_MISMATCH");
            require("OPEN".equals(work.status()), 409, "WORK_CLOSED");
            if (action.equals("offer")) {
                // The farm and work locks protect this snapshot. Stale offers still go through expiry.
                require(!db.hasPendingTransfer(farm, work), 409, "TRANSFER_UNAVAILABLE");
                db.expireTransfers(farm);
                var proposal = db.propose(farm, id, user.id(), body.memberId(), body.reason().trim());
                require(proposal != null, 409, "TRANSFER_UNAVAILABLE");
                return proposal;
            }
            require(db.notifyWork(farm, id, action.equals("follow-up")) > 0, 409, "REMINDER_UNAVAILABLE");
            return id;
        });
    }

    public UUID respond(UUID farm, UUID id, String action) {
        boolean cancel = action.equals("cancel");
        var command = access.transferResponse(farm, actor -> !cancel && db.differentRecipient(farm, id, actor));
        var scope = command.scope();
        var user = scope.user();
        if (cancel) scope.manage();
        return command.execute(id, null, () -> {
            String status = switch (action) {
                case "accept" -> "ACCEPTED";
                case "decline" -> "DECLINED";
                default -> "CANCELLED";
            };
            // Reject settled or unrelated requests before loading the work and coverage views.
            // The conditional update remains authoritative for expiry, ownership and permissions.
            require(db.awaitingResponse(farm, id, user.id(), status), 409, "TRANSFER_UNAVAILABLE");
            var work = db.respond(farm, id, user.id(), status);
            require(work != null, 409, "TRANSFER_UNAVAILABLE");
            if (action.equals("accept")) {
                var current = db.lockWork(farm, work);
                if (current.kind().equals("CASE")) {
                    require(db.confirmedCase(farm, id) == 1, 409, "CASE_HANDOVER_UNAVAILABLE");
                    inbox.completeHandover(current.source(), user.id());
                }
                require(items.reassignDuty(user.id(), work) == 1, 409, "TRANSFER_UNAVAILABLE");
            }
            return id;
        });
    }
}
