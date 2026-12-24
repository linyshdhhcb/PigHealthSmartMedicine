package com.linyi.pighealth.system;

import static com.linyi.pighealth.system.Access.*;
import static com.linyi.pighealth.system.ApiError.*;
import static com.linyi.pighealth.system.IdentityService.login;

import com.fasterxml.jackson.databind.ObjectMapper;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.*;
import java.util.*;

@Service
@Transactional
public class GovernanceService {
    record Farm(String code, String name, String timezone, String targetIdentity) {}

    record Invite(
            String targetIdentity,
            List<Binding> bindings,
            OffsetDateTime validTo,
            boolean vetVerified) {}

    record Issue(UUID id, String challenge) {}

    private final JdbcTemplate db;
    private final Access access;
    private final ObjectMapper mapper;

    GovernanceService(JdbcTemplate db, Access access, ObjectMapper mapper) {
        this.db = db;
        this.access = access;
        this.mapper = mapper;
    }

    public Object platform(String kind) {
        access.platform();
        return switch (kind) {
            case "accounts" ->
                    db.queryForList(
                            """
                            select a.id,login_norm as login,admin,enabled,password_hash is not null as activated,
                            row_version as "rowVersion",g.id as "grantId" from account a left join admin_grant g
                            on g.account_id=a.id and g.revoked_at is null order by login_norm
                            """);
            case "farms" ->
                    db.queryForList(
                            """
                            select id,code,name,timezone,status,row_version as "rowVersion" from farm order by code
                            """);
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
                                db
                                        .queryForList(
                                                "select account_id from admin_grant where id=? and"
                                                        + " revoked_at is null for update",
                                                UUID.class,
                                                id)
                                        .stream()
                                        .findFirst()
                                        .orElseThrow(() -> new ApiError(404, "NOT_FOUND"));
                    // A different enabled administrator must remain in control.
                    require(!account.equals(u.id()), 403, "ACTION_FORBIDDEN");
                    require(
                            db.update(
                                            """
                                            update account set admin=?,row_version=row_version+1,challenge_digest=null
                                            where id=? and enabled and password_hash is not null and admin<>? and row_version=?
                                            """,
                                            promote,
                                            account,
                                            promote,
                                            access.version())
                                    == 1,
                            412,
                            "VERSION_MISMATCH");
                    db.update(
                            "update device_session set revoked_at=now() where account_id=? and"
                                    + " revoked_at is null",
                            account);
                    if (promote)
                        return db.queryForObject(
                                "insert into admin_grant(account_id,granted_by) values(?,?)"
                                        + " returning id",
                                UUID.class,
                                account,
                                u.id());
                    db.update(
                            "update admin_grant set revoked_at=now(),revoked_by=? where id=?",
                            u.id(),
                            id);
                    return id;
                });
    }

    public Issue account(String name, UUID target, String reason) {
        User u = access.platform();
        String challenge = secret();
        UUID id = target;
        if (id == null)
            id =
                    db.queryForObject(
                            "insert into account(login_norm) values(?) returning id",
                            UUID.class,
                            login(name));
        else field(reason, 240);
        require(
                db.update(
                                """
                                update account set challenge_digest=?,challenge_until=now()+interval '30 minutes'
                                where id=? and enabled and not admin
                                """,
                                digest(challenge),
                                id)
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
                    boolean enable = action.equals("enable");
                    require(
                            db.update(
                                            """
                                            update account set enabled=?,row_version=row_version+1,challenge_digest=null
                                            where id=? and not admin and enabled<>? and row_version=?
                                            """,
                                            enable,
                                            id,
                                            enable,
                                            access.version())
                                    == 1,
                            412,
                            "VERSION_MISMATCH");
                    if (!enable) {
                        db.update(
                                "update device_session set revoked_at=now() where account_id=? and"
                                        + " revoked_at is null",
                                id);
                        db.update(
                                "update invitation set status='REVOKED' where (target=? or"
                                        + " issued_by=?) and status='PENDING'",
                                id,
                                id);
                        db.update(
                                """
                                update farm set status='FROZEN',row_version=row_version+1 where status='ACTIVE'
                                and id in (select m.farm_id from membership m join role_grant g on g.membership_id=m.id
                                where m.account_id=? and g.role='FARM_MANAGER' and g.revoked_at is null)
                                """,
                                id);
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
                db.queryForObject(
                        """
                        insert into farm(code,name,timezone,status) values(?,?,?,'PREPARING') returning id
                        """,
                        UUID.class,
                        code(body.code()),
                        field(body.name(), 80),
                        body.timezone());
        access.audit(u, null, "REGISTER_FARM", id, null);
        return first(u, id, body.targetIdentity());
    }

    public Issue reissue(UUID farm, String target) {
        var u = access.platform();
        require(
                !db.queryForList(
                                "select id from farm where id=? and status='PREPARING' for update",
                                farm)
                        .isEmpty(),
                409,
                "FARM_NOT_PREPARING");
        db.update(
                "update invitation set status='REVOKED' where farm_id=? and status='PENDING'",
                farm);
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
                    boolean freeze = action.equals("freeze");
                    require(
                            db.update(
                                            """
                                            update farm set status=?,row_version=row_version+1 where id=? and status=? and row_version=?
                                            """,
                                            freeze ? "FROZEN" : "ACTIVE",
                                            farm,
                                            freeze ? "ACTIVE" : "FROZEN",
                                            access.version())
                                    == 1,
                            412,
                            "VERSION_MISMATCH");
                    if (!freeze)
                        require(
                                !db.queryForList(
                                                """
                                                select m.id from membership m join account a on m.account_id=a.id
                                                join role_grant g on g.membership_id=m.id where m.farm_id=? and m.status='ACTIVE'
                                                and a.enabled and g.role='FARM_MANAGER' and g.revoked_at is null
                                                """,
                                                farm)
                                        .isEmpty(),
                                409,
                                "MANAGER_REQUIRED");
                    if (freeze)
                        db.update(
                                "update invitation set status='REVOKED' where farm_id=? and"
                                        + " status='PENDING'",
                                farm);
                    return farm;
                });
    }

    public Object list(UUID farm, String kind) {
        access.farm(farm, false).manage();
        return switch (kind) {
            case "members" ->
                    db.queryForList(
                            """
                            select m.id,a.login_norm as login,m.status,m.row_version as "rowVersion",
                            string_agg(distinct g.role,',') as roles,
                            json_agg(json_build_object('role',g.role,'houseId',g.house_id,'penId',g.pen_id) order by g.id)
                            filter(where g.id is not null)::text as "grantDetails",
                            case when bool_or(g.role='VET' and g.vet_verified_at is null) then '待核验'
                                 when bool_or(g.role='VET' and g.valid_to<=now()) then '已到期'
                                 when bool_or(g.role='VET') then '已核验' end as "vetStatus",
                            string_agg(g.role||' · '||coalesce(h.name,p.name,case when g.role='FARM_MANAGER'
                            then '全场' else '未分区' end),' / ') as scopes, max(g.valid_to) as "validTo"
                            from membership m join account a on m.account_id=a.id
                            left join role_grant g on g.membership_id=m.id and g.revoked_at is null
                            left join house h on h.id=g.house_id left join pen p on p.id=g.pen_id
                            where m.farm_id=? group by m.id,a.login_norm order by a.login_norm
                            """,
                            farm);
            case "invitations" ->
                    db.queryForList(
                            """
                            select i.id,a.login_norm as login,i.expires_at as "expiresAt",
                            case when i.vet_verified_at is not null then '已核验'
                                 when i.bindings @> '[{"role":"VET"}]'::jsonb then '须重邀' end as "vetStatus" from invitation i
                            join account a on i.target=a.id where i.farm_id=? and i.status='PENDING' and i.expires_at>now()
                            """,
                            farm);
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
                        !db.queryForList(
                                        "select id from house where farm_id=? and id=? and enabled",
                                        farm,
                                        b.houseId())
                                .isEmpty(),
                        404,
                        "NOT_FOUND");
            if (b.penId() != null)
                require(
                        !db.queryForList(
                                        "select id from pen where farm_id=? and id=? and enabled",
                                        farm,
                                        b.penId())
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
                db.queryForList(
                        """
                        select id from account where login_norm=? and enabled and id<>?
                        and not exists(select 1 from membership where farm_id=? and account_id=account.id and status<>'REMOVED')
                        """,
                        UUID.class,
                        login(body.targetIdentity()),
                        u.id(),
                        farm);
        require(!targets.isEmpty(), 409, "TARGET_UNAVAILABLE");
        UUID target = targets.getFirst();
        db.update(
                """
                update invitation set status='EXPIRED' where farm_id=? and target=?
                and status='PENDING' and expires_at<=now()
                """,
                farm,
                target);
        String token = secret();
        boolean vet = body.bindings().stream().anyMatch(b -> "VET".equals(b.role()));
        UUID id =
                db.queryForObject(
                        """
                        insert into invitation(farm_id,target,issued_by,bindings,token_digest,expires_at,valid_to,vet_verified_at)
                        values(?,?,?,?::jsonb,?,now()+interval '48 hours',?,case when ? then now() end) returning id
                        """,
                        UUID.class,
                        farm,
                        target,
                        u.id(),
                        mapper.valueToTree(body.bindings()).toString(),
                        digest(token),
                        body.validTo(),
                        vet);
        if (vet) access.audit(u, farm, "VET_VERIFIED_INVITE", id, null);
        access.audit(u, first ? null : farm, "INVITE", id, null);
        return new Issue(id, token);
    }

    public void respond(String token, boolean accept) {
        var u = access.user();
        var invitations =
                db.queryForList(
                        """
                        select id,farm_id,issued_by,bindings::text as grants,valid_to,vet_verified_at from invitation
                        where token_digest=? and target=? and status='PENDING' and expires_at>now()
                        """,
                        digest(field(token, 100)),
                        u.id());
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
                !db.queryForList(
                                "select id from farm where id=? and status=? for update",
                                farm,
                                first ? "PREPARING" : "ACTIVE")
                        .isEmpty(),
                409,
                "FARM_UNAVAILABLE");
        if (accept && !first)
            validate(farm, new Invite(null, grants, null, row.get("vet_verified_at") != null));
        require(
                db.update(
                                """
                                update invitation set status=? where id=? and status='PENDING' and expires_at>now()
                                and (valid_to is null or valid_to>now())
                                """,
                                accept ? "ACCEPTED" : "DECLINED",
                                id)
                        == 1,
                409,
                "INVITATION_CLOSED");
        if (accept) {
            if (first)
                db.update(
                        "update farm set status='ACTIVE',row_version=row_version+1 where id=?",
                        farm);
            UUID member =
                    db.queryForObject(
                            """
                            insert into membership(farm_id,account_id,status) values(?,?,'ACTIVE')
                            on conflict(farm_id,account_id) do update set status='ACTIVE',row_version=membership.row_version+1
                            returning id
                            """,
                            UUID.class,
                            farm,
                            u.id());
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
        db.update(
                "update role_grant set revoked_at=now() where membership_id=? and revoked_at is"
                        + " null",
                member);
        for (Binding b : grants)
            db.update(
                    """
                    insert into role_grant(farm_id,membership_id,role,house_id,pen_id,granted_by,valid_to,vet_verified_at)
                    values(?,?,?,?,?,?,?,?)
                    """,
                    farm,
                    member,
                    b.role(),
                    b.houseId(),
                    b.penId(),
                    issuer,
                    until,
                    "VET".equals(b.role()) ? verifiedAt : null);
        db.update(
                """
                update work_item w set assignee=k.owner_vet_id,queue=null,round_no=w.round_no+1,row_version=w.row_version+1
                from open_clinical_case k join membership m on m.account_id=k.owner_vet_id and m.farm_id=k.farm_id
                where w.farm_id=? and m.id=? and w.kind='CASE' and w.status='OPEN' and w.queue='MANAGER'
                and w.source_id=k.id
                """,
                farm,
                member);
        db.update(
                """
                update work_item set assignee=null,queue='MANAGER',round_no=round_no+1,row_version=row_version+1
                where id in (select id from work_state where farm_id=? and current_status='UNASSIGNED'
                    and assignee=(select account_id from membership where id=?))
                """,
                farm,
                member);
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
                                db.update(
                                                "update invitation set status='REVOKED' where"
                                                    + " farm_id=? and id=? and status='PENDING'",
                                                farm,
                                                id)
                                        == 1,
                                404,
                                "NOT_FOUND");
                        return id;
                    }
                    var targets =
                            db.queryForList(
                                    """
                                    select id from membership m where farm_id=? and id=? and account_id<>? and status<>'REMOVED'
                                    and not exists(select 1 from role_grant where membership_id=m.id and role='FARM_MANAGER'
                                    and revoked_at is null)
                                    """,
                                    farm,
                                    id,
                                    u.id());
                    require(!targets.isEmpty(), 404, "NOT_FOUND");
                    if (grants != null) validate(farm, grants);
                    else field(reason, 240);
                    String state =
                            grants != null
                                    ? "ACTIVE"
                                    : action.equals("remove") ? "REMOVED" : "SUSPENDED";
                    require(
                            db.update(
                                            "update membership set"
                                                + " status=?,row_version=row_version+1 where id=?"
                                                + " and row_version=?",
                                            state,
                                            id,
                                            access.version())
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
                                    ? db.queryForObject("select now()", java.sql.Timestamp.class)
                                    : null);
                    return id;
                });
    }
}
