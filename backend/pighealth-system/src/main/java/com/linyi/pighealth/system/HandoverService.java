package com.linyi.pighealth.system;

import static com.linyi.pighealth.system.ApiError.*;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

@Service
@Transactional
public class HandoverService {
    private final Access access;
    private final JdbcTemplate db;

    HandoverService(Access access, JdbcTemplate db) {
        this.access = access;
        this.db = db;
    }

    public Object list(boolean platform) {
        var actor = platform ? access.platform() : access.user();
        return db.queryForList(
                """
                select t.id,f.name,f.code,a.login_norm as login,t.status,t.reason,t.expires_at as "expiresAt",
                t.row_version as "rowVersion",t.incoming=? as recipient from manager_handover t
                join account a on t.incoming=a.id join farm f on t.farm_id=f.id
                where ( ? or t.incoming=? or t.initiated_by=? ) and t.expires_at>now()
                and t.status in ('PENDING','ACCEPTED') order by t.expires_at
                """,
                actor.id(),
                platform,
                actor.id(),
                actor.id());
    }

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
                            !db.queryForList(
                                            "select id from farm where id=? and status=? for"
                                                    + " update",
                                            farm,
                                            emergency ? "FROZEN" : "ACTIVE")
                                    .isEmpty(),
                            409,
                            "FARM_UNAVAILABLE");
                    var managers =
                            db.queryForList(
                                    """
                                    select a.id from account a join membership m on a.id=m.account_id
                                    join role_grant g on g.membership_id=m.id where g.farm_id=? and g.role='FARM_MANAGER'
                                    and g.revoked_at is null and a.enabled=?
                                    """,
                                    UUID.class,
                                    farm,
                                    !emergency);
                    require(!managers.isEmpty(), 409, "HANDOVER_UNAVAILABLE");
                    UUID outgoing = managers.getFirst();
                    var targets =
                            db.queryForList(
                                    """
                                    select id from account where login_norm=? and enabled and password_hash is not null
                                    and id not in (?,?) and not exists(select 1 from membership m where m.account_id=account.id
                                    and m.farm_id=? and m.status='SUSPENDED')
                                    """,
                                    UUID.class,
                                    IdentityService.login(target),
                                    outgoing,
                                    user.id(),
                                    farm);
                    require(!targets.isEmpty(), 409, "TARGET_UNAVAILABLE");
                    db.update(
                            """
                            update manager_handover set status='CANCELLED' where farm_id=? and
                            status in ('PENDING','ACCEPTED') and (expires_at<=now() or ?)
                            """,
                            farm,
                            emergency);
                    return db.queryForObject(
                            """
                            insert into manager_handover(farm_id,outgoing,incoming,initiated_by,reason)
                            values(?,?,?,?,?) returning id
                            """,
                            UUID.class,
                            farm,
                            outgoing,
                            targets.getFirst(),
                            user.id(),
                            reason);
                });
    }

    public UUID respond(UUID id, String action, boolean platform) {
        var user = platform ? access.platform() : access.user();
        require(
                platform ? !action.equals("accept") : !action.equals("confirm"),
                403,
                "ACTION_FORBIDDEN");
        var visible =
                db.queryForList(
                        """
                        select farm_id from manager_handover where id=? and (? or incoming=? or initiated_by=?)
                        """,
                        UUID.class,
                        id,
                        platform,
                        user.id(),
                        user.id());
        require(!visible.isEmpty(), 404, "NOT_FOUND");
        UUID farm = visible.getFirst();
        return access.command(
                user,
                platform ? null : farm,
                id,
                null,
                () -> {
                    db.queryForList("select id from farm where id=? for update", farm);
                    var rows =
                            db.queryForList(
                                    """
                                    select * from manager_handover where id=? and row_version=? and expires_at>now()
                                    and status in ('PENDING','ACCEPTED') for update
                                    """,
                                    id,
                                    access.version());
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
                    db.update(
                            "update manager_handover set status=?,row_version=row_version+1 where"
                                    + " id=?",
                            state,
                            id);
                    if (platform) access.audit(user, farm, "HANDOVER_" + state, id, null);
                    return id;
                });
    }

    private void transfer(UUID farm, UUID outgoing, UUID incoming, UUID approver) {
        require(
                !db.queryForList(
                                "select id from account where id=? and enabled for share", incoming)
                        .isEmpty(),
                409,
                "TARGET_UNAVAILABLE");
        require(
                db.update(
                                """
                                update role_grant g set revoked_at=now() from membership m where m.id=g.membership_id
                                and m.account_id=? and m.farm_id=? and g.role='FARM_MANAGER' and g.revoked_at is null
                                """,
                                outgoing,
                                farm)
                        == 1,
                409,
                "HANDOVER_UNAVAILABLE");
        db.update(
                """
                update membership m set status='REMOVED',row_version=row_version+1 where farm_id=? and account_id=?
                and not exists(select 1 from role_grant where membership_id=m.id and revoked_at is null)
                """,
                farm,
                outgoing);
        var members =
                db.queryForList(
                        """
                        insert into membership(farm_id,account_id,status) values(?,?,'ACTIVE')
                        on conflict(farm_id,account_id) do update set status='ACTIVE',row_version=membership.row_version+1
                        where membership.status<>'SUSPENDED' returning id
                        """,
                        UUID.class,
                        farm,
                        incoming);
        require(!members.isEmpty(), 409, "TARGET_UNAVAILABLE");
        db.update(
                """
                update invitation set status='REVOKED' where farm_id=? and (target=? or issued_by=?) and status='PENDING'
                """,
                farm,
                incoming,
                outgoing);
        db.update(
                """
                insert into role_grant(farm_id,membership_id,role,granted_by) values(?,?,'FARM_MANAGER',?)
                """,
                farm,
                members.getFirst(),
                approver);
        // Notify the new supervisor through the normal delivery trigger. Keep ownership
        // of assigned work and the original deadlines unchanged.
        db.update(
                """
                update work_item set round_no=round_no+1,row_version=row_version+1
                where farm_id=? and space='FARM' and queue='MANAGER' and status='OPEN'
                """,
                farm);
    }
}
