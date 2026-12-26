package com.linyi.pighealth.system.service.impl;

import com.linyi.pighealth.system.service.HandoverService;
import com.linyi.pighealth.system.service.IdentityService;

import com.linyi.pighealth.system.security.Access;

import static com.linyi.pighealth.system.exception.ApiError.*;

import com.linyi.pighealth.system.mapper.HandoverServiceMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

@Service
@Transactional
public class HandoverServiceImpl implements HandoverService {
    private final Access access;
    private final HandoverServiceMapper mapper;

    public HandoverServiceImpl(Access access, HandoverServiceMapper mapper) {
        this.access = access;
        this.mapper = mapper;
    }

    @Override
    public Object list(boolean platform) {
        var actor = platform ? access.platform() : access.user();
        return mapper.findHandovers(actor.id(), platform);
    }

    @Override
    public UUID propose(UUID farm, String target, String reason, boolean emergency) {
        Access.User user;
        if (emergency) user = access.platform();
        else {
            var scope = access.farm(farm, true);
            scope.manage();
            user = scope.user();
        }
        return access.command(
                user,
                emergency ? null : farm,
                target,
                field(reason, 240),
                () -> {
                    require(
                            !mapper.lockFarmStatus(farm, emergency ? "FROZEN" : "ACTIVE")
                                    .isEmpty(),
                            409,
                            "FARM_UNAVAILABLE");
                    var managers =
                            mapper.findOutgoingManagers(farm, !emergency);
                    require(!managers.isEmpty(), 409, "HANDOVER_UNAVAILABLE");
                    UUID outgoing = managers.getFirst();
                    var targets =
                            mapper.findTargetAccounts(IdentityService.login(target), outgoing, user.id(), farm);
                    require(!targets.isEmpty(), 409, "TARGET_UNAVAILABLE");
                    mapper.cancelExpired(farm, emergency);
                    return mapper.insertHandover(farm, outgoing, targets.getFirst(), user.id(), reason);
                });
    }

    @Override
    public UUID respond(UUID id, String action, boolean platform) {
        // A platform decision never mutates the reviewer's own session.
        var user = platform ? access.platformCommand() : access.user();
        require(
                platform ? !action.equals("accept") : !action.equals("confirm"),
                403,
                "ACTION_FORBIDDEN");
        var visible =
                mapper.findVisibleFarm(id, platform, user.id());
        require(!visible.isEmpty(), 404, "NOT_FOUND");
        UUID farm = visible.getFirst();
        return access.handoverCommand(
                user,
                platform ? null : farm,
                id,
                () -> {
                    mapper.lockFarm(farm);
                    var rows =
                            mapper.lockHandover(id, access.version());
                    require(!rows.isEmpty(), 412, "VERSION_MISMATCH");
                    var row = rows.getFirst();
                    var incoming = (UUID) row.get("incoming");
                    String state = "CANCELLED";
                    if (action.equals("accept")) {
                        require(
                                incoming.equals(user.id()) && "PENDING".equals(row.get("status")),
                                403,
                                "ACTION_FORBIDDEN");
                        state = "ACCEPTED";
                    } else if (action.equals("confirm")) {
                        require(
                                "ACCEPTED".equals(row.get("status"))
                                        && !incoming.equals(user.id())
                                        && !row.get("outgoing").equals(user.id()),
                                403,
                                "ACTION_FORBIDDEN");
                        transfer(farm, (UUID) row.get("outgoing"), incoming, user.id());
                        state = "CONFIRMED";
                    }
                    // Confirmation may also wait on the incoming account after locking the proposal.
                    // Reject and roll back the entire role transfer if it expired meanwhile.
                    require(mapper.updateState(state, id) == 1, 412, "VERSION_MISMATCH");
                    if (platform) access.audit(user, farm, "HANDOVER_" + state, id, null);
                    return id;
                });
    }

    private void transfer(UUID farm, UUID outgoing, UUID incoming, UUID approver) {
        require(
                !mapper.lockEnabledAccount(incoming)
                        .isEmpty(),
                409,
                "TARGET_UNAVAILABLE");
        require(
                mapper.revokeManagerRole(outgoing, farm)
                        == 1,
                409,
                "HANDOVER_UNAVAILABLE");
        mapper.removeEmptyMembership(farm, outgoing);
        var members =
                mapper.activateMembership(farm, incoming);
        require(!members.isEmpty(), 409, "TARGET_UNAVAILABLE");
        mapper.revokeInvitations(farm, incoming, outgoing);
        mapper.grantManagerRole(farm, members.getFirst(), approver);
        // Notify the new supervisor through the normal delivery trigger. Keep ownership
        // of assigned work and the original deadlines unchanged.
        mapper.notifyWorkQueue(farm);
    }
}
