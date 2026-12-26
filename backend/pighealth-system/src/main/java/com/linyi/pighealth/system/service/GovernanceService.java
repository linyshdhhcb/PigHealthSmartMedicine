package com.linyi.pighealth.system.service;

import com.linyi.pighealth.system.dto.GovernanceRequests.Farm;
import com.linyi.pighealth.system.dto.GovernanceRequests.Invite;
import com.linyi.pighealth.system.vo.GovernanceResponses.Issue;

import com.linyi.pighealth.system.exception.ApiError;
import com.linyi.pighealth.system.security.Access;

import static com.linyi.pighealth.system.security.Access.*;
import static com.linyi.pighealth.system.exception.ApiError.*;
import static com.linyi.pighealth.system.service.IdentityService.login;

import com.fasterxml.jackson.databind.ObjectMapper;

import com.linyi.pighealth.system.mapper.GovernanceServiceMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.*;
import java.util.*;

@Service
@Transactional
public class GovernanceService {



    private final GovernanceServiceMapper persistence;
    private final Access access;
    private final ObjectMapper mapper;

    public GovernanceService(GovernanceServiceMapper persistence, Access access, ObjectMapper mapper) {
        this.persistence = persistence;
        this.access = access;
        this.mapper = mapper;
    }

    public Object platform(String kind) {
        access.platform();
        return switch (kind) {
            case "accounts" ->
                    persistence.findAccounts();
            case "farms" ->
                    persistence.findFarms();
            default -> throw new ApiError(404, "NOT_FOUND");
        };
    }

    public UUID admin(UUID id, boolean promote, String reason) {
        var u = access.platform();
        require(id != null, 400, "INVALID_REQUEST");
        return access.command(
                u,
                null,
                id,
                field(reason, 240),
                () -> {
                    UUID account = id;
                    if (!promote)
                        account =
                                persistence.lockAdminGrant(id)
                                        .stream()
                                        .findFirst()
                                        .orElseThrow(() -> new ApiError(404, "NOT_FOUND"));
                    // A different enabled administrator must remain in control.
                    require(!account.equals(u.id()), 403, "ACTION_FORBIDDEN");
                    UUID grant = persistence.changeAdminGrant(
                            promote, account, access.version(), u.id(), id);
                    require(grant != null, 412, "VERSION_MISMATCH");
                    persistence.revokeSessionsForAdminChange(account);
                    return grant;
                });
    }

    public Issue account(String name, UUID target, String reason) {
        User u = access.platform();
        String challenge = secret();
        UUID id = target;
        if (id == null)
            id =
                    persistence.insertAccount(login(name));
        else field(reason, 240);
        require(
                persistence.setChallenge(digest(challenge), id)
                        == 1,
                404,
                "NOT_FOUND");
        access.audit(u, null, target == null ? "CREATE_ACCOUNT" : "RESET_CHALLENGE", id, reason);
        return new Issue(id, challenge);
    }

    public UUID toggle(UUID id, String action, String reason) {
        var u = access.platform();
        return access.command(
                u,
                null,
                id,
                field(reason, 240),
                () -> {
                    if (action.equals("sign-out-all")) {
                        require(!u.id().equals(id), 403, "ACTION_FORBIDDEN");
                        require(persistence.advanceSessionEpoch(id, access.version()) == 1, 412, "VERSION_MISMATCH");
                        persistence.revokeSessionsForAdminChange(id);
                        return id;
                    }
                    boolean enable = action.equals("enable");
                    require(
                            persistence.toggleAccount(enable, id, access.version())
                                    == 1,
                            412,
                            "VERSION_MISMATCH");
                    if (!enable) {
                        persistence.revokeDisabledSessions(id);
                        persistence.revokeDisabledInvitations(id);
                        persistence.freezeManagedFarms(id);
                    }
                    return id;
                });
    }

    public Issue register(Farm body) {
        User u = access.platform();
        require(
                body.timezone() != null && ZoneId.getAvailableZoneIds().contains(body.timezone()),
                422,
                "INVALID_ZONE");
        UUID id =
                persistence.registerFarm(code(body.code()), field(body.name(), 80), body.timezone());
        access.audit(u, null, "REGISTER_FARM", id, null);
        return first(u, id, body.targetIdentity());
    }

    public Issue reissue(UUID farm, String target) {
        var u = access.platform();
        require(
                !persistence.lockPreparingFarm(farm)
                        .isEmpty(),
                409,
                "FARM_NOT_PREPARING");
        persistence.revokePreparingInvitations(farm);
        return first(u, farm, target);
    }

    private Issue first(User u, UUID farm, String target) {
        Issue invitation =
                issue(
                        u,
                        farm,
                        new Invite(
                                target,
                                List.of(new Binding("FARM_MANAGER", null, null)),
                                null,
                                false),
                        true);
        return new Issue(farm, invitation.challenge());
    }

    public UUID freeze(UUID farm, String action, String reason) {
        User u = access.platform();
        return access.command(
                u,
                null,
                farm,
                field(reason, 240),
                () -> {
                    transition(farm, action.equals("freeze"), access.version());
                    return farm;
                });
    }

    void transition(UUID farm, boolean freeze, long version) {
        require(
                persistence.updateFarmStatus(freeze ? "FROZEN" : "ACTIVE", farm, freeze ? "ACTIVE" : "FROZEN", version)
                        == 1,
                412,
                "VERSION_MISMATCH");
        if (!freeze)
            require(
                    !persistence.findActiveManager(farm)
                            .isEmpty(),
                    409,
                    "MANAGER_REQUIRED");
        if (freeze)
            persistence.revokeFrozenInvitations(farm);
    }

    public Object list(UUID farm, String kind) {
        access.farm(farm, false).manage();
        return switch (kind) {
            case "members" ->
                    persistence.findMembers(farm);
            case "invitations" ->
                    persistence.findInvitations(farm);
            default -> throw new ApiError(404, "NOT_FOUND");
        };
    }

    private void validate(UUID farm, Invite body) {
        require(
                body.bindings() != null
                        && !body.bindings().isEmpty()
                        && body.bindings().size() <= 100
                        && new HashSet<>(body.bindings()).size() == body.bindings().size(),
                422,
                "INVALID_GRANT");
        require(
                body.validTo() == null || body.validTo().isAfter(OffsetDateTime.now()),
                422,
                "INVALID_EXPIRY");
        for (Binding b : body.bindings()) {
            require(
                    b != null
                            && ("WORKER".equals(b.role()) || "VET".equals(b.role()))
                            && (b.houseId() == null || b.penId() == null),
                    422,
                    "INVALID_GRANT");
            require(
                    !"VET".equals(b.role()) || body.vetVerified(),
                    422,
                    "VET_VERIFICATION_REQUIRED");
            if (b.houseId() != null)
                require(
                        !persistence.findEnabledHouse(farm, b.houseId())
                                .isEmpty(),
                        404,
                        "NOT_FOUND");
            if (b.penId() != null)
                require(
                        !persistence.findEnabledPen(farm, b.penId())
                                .isEmpty(),
                        404,
                        "NOT_FOUND");
        }
    }

    public Issue invite(UUID farm, Invite body) {
        Scope scope = access.farm(farm, true);
        scope.manage();
        validate(farm, body);
        return issue(scope.user(), farm, body, false);
    }

    private Issue issue(User u, UUID farm, Invite body, boolean first) {
        var targets =
                persistence.findInviteTarget(login(body.targetIdentity()), u.id(), farm);
        require(!targets.isEmpty(), 409, "TARGET_UNAVAILABLE");
        UUID target = targets.getFirst();
        persistence.expireInvitations(farm, target);
        String token = secret();
        boolean vet = body.bindings().stream().anyMatch(b -> "VET".equals(b.role()));
        UUID id =
                persistence.insertInvitation(farm, target, u.id(), mapper.valueToTree(body.bindings()).toString(), digest(token), body.validTo(), vet);
        if (vet) access.audit(u, farm, "VET_VERIFIED_INVITE", id, null);
        access.audit(u, first ? null : farm, "INVITE", id, null);
        return new Issue(id, token);
    }

    public void respond(String token, boolean accept) {
        var u = access.user();
        var invitations =
                persistence.findInvitationByToken(digest(field(token, 100)), u.id());
        require(!invitations.isEmpty(), 404, "NOT_FOUND");
        var row = invitations.getFirst();
        UUID farm = (UUID) row.get("farm_id"),
                id = (UUID) row.get("id"),
                issuer = (UUID) row.get("issued_by");
        List<Binding> grants;
        try {
            grants = List.of(mapper.readValue((String) row.get("grants"), Binding[].class));
        } catch (java.io.IOException e) {
            throw new IllegalStateException(e);
        }
        boolean first = "FARM_MANAGER".equals(grants.getFirst().role());
        require(
                !persistence.lockAvailableFarm(farm, first ? "PREPARING" : "ACTIVE")
                        .isEmpty(),
                409,
                "FARM_UNAVAILABLE");
        if (accept && !first)
            validate(farm, new Invite(null, grants, null, row.get("vet_verified_at") != null));
        require(
                persistence.respondInvitation(accept ? "ACCEPTED" : "DECLINED", id)
                        == 1,
                409,
                "INVITATION_CLOSED");
        if (accept) {
            if (first)
                persistence.activateFarm(farm);
            UUID member =
                    persistence.activateMembership(farm, u.id());
            replace(farm, member, issuer, grants, row.get("valid_to"), row.get("vet_verified_at"));
        }
        access.audit(u, farm, accept ? "ACCEPT" : "DECLINE", id, null);
    }

    private void replace(
            UUID farm,
            UUID member,
            UUID issuer,
            List<Binding> grants,
            Object until,
            Object verifiedAt) {
        persistence.revokeMemberGrants(member);
        for (Binding b : grants)
            persistence.insertRoleGrant(farm, member, b.role(), b.houseId(), b.penId(), issuer, until, "VET".equals(b.role()) ? verifiedAt : null);
        persistence.restoreAssignedCases(farm, member);
        persistence.requeueUnavailableOwner(farm, member);
    }

    public UUID change(UUID farm, UUID id, String action, Invite grants, String reason) {
        var scope = access.farm(farm, true);
        scope.manage();
        var u = scope.user();
        return access.command(
                u,
                farm,
                List.of(Objects.toString(grants), Objects.toString(reason)),
                reason,
                () -> {
                    if (action.equals("revoke")) {
                        require(
                                persistence.revokeInvitation(farm, id)
                                        == 1,
                                404,
                                "NOT_FOUND");
                        return id;
                    }
                    var targets =
                            persistence.findChangeableMember(farm, id, u.id());
                    require(!targets.isEmpty(), 404, "NOT_FOUND");
                    if (grants != null) validate(farm, grants);
                    else field(reason, 240);
                    String state =
                            grants != null
                                    ? "ACTIVE"
                                    : action.equals("remove") ? "REMOVED" : "SUSPENDED";
                    require(
                            persistence.updateMemberStatus(state, id, access.version())
                                    == 1,
                            412,
                            "VERSION_MISMATCH");
                    boolean vet =
                            grants != null
                                    && grants.bindings().stream()
                                            .anyMatch(b -> "VET".equals(b.role()));
                    if (vet) access.audit(u, farm, "VET_VERIFIED_GRANT", id, null);
                    replace(
                            farm,
                            id,
                            u.id(),
                            grants == null ? List.of() : grants.bindings(),
                            grants == null ? null : grants.validTo(),
                            vet
                                    ? persistence.currentTimestamp()
                                    : null);
                    return id;
                });
    }
}
