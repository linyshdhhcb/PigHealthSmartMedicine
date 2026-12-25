package com.linyi.pighealth.system;

import static com.linyi.pighealth.system.ApiError.*;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

@Service
@Transactional
public class WechatIdentity {
    private final IdentityService identity;
    private final Access access;
    private final JdbcTemplate db;

    WechatIdentity(IdentityService identity, Access access, JdbcTemplate db) {
        this.identity = identity;
        this.access = access;
        this.db = db;
    }

    public Object login(WechatGateway.Subject subject, String name, String password, boolean bind) {
        if (bind) {
            UUID actor = identity.verify(name, password);
            bindTo(subject, actor);
        }
        var record =
                db
                        .queryForList(
                                """
                                select b.id,b.account_id from identity_binding b join account a on a.id=b.account_id and a.enabled
                                where b.provider='WECHAT' and b.client_id=? and b.subject_digest=? and b.revoked_at is null for share of a,b
                                """,
                                subject.appId(),
                                subject.digest())
                        .stream()
                        .findFirst()
                        .orElseThrow(() -> new ApiError(401, "WECHAT_NOT_BOUND"));
        return identity.issue((UUID) record.get("account_id"), "微信小程序", (UUID) record.get("id"));
    }

    private UUID bindTo(WechatGateway.Subject subject, UUID account) {
        var id =
                db
                        .queryForList(
                                """
                                insert into identity_binding(account_id,provider,client_id,subject_digest)
                                values(?,'WECHAT',?,?) on conflict do nothing returning id
                                """,
                                UUID.class,
                                account,
                                subject.appId(),
                                subject.digest())
                        .stream()
                        .findFirst()
                        .orElseThrow(() -> new ApiError(409, "WECHAT_ALREADY_BOUND"));
        db.update(
                "insert into audit_event(actor,action,subject,request_id)"
                        + " values(?,'WECHAT_BIND',?,?)",
                account,
                id,
                access.trace());
        return id;
    }

    public UUID bind(WechatGateway gateway, String code) {
        var u = access.current();
        access.requireWeb(u);
        return bindTo(gateway.exchange(code), u.id());
    }

    public Object list() {
        var u = access.current();
        return db.queryForList(
                "select id,created_at as \"createdAt\" from identity_binding where account_id=? and"
                        + " revoked_at is null order by created_at",
                u.id());
    }

    public void unlink(UUID id) {
        var u = access.current();
        require(
                db.update(
                                "update identity_binding set revoked_at=clock_timestamp() where"
                                        + " id=? and account_id=? and revoked_at is null",
                                id,
                                u.id())
                        == 1,
                404,
                "NOT_FOUND");
        db.update(
                "update device_session set revoked_at=clock_timestamp() where binding_id=? and"
                        + " revoked_at is null",
                id);
        access.audit(u, null, "WECHAT_UNBIND", id, null);
    }

    public Object receipt(UUID farm, UUID key) {
        var u = access.farm(farm, false).user();
        return db
                .queryForList(
                        "select subject as id,created_at as \"receivedAt\" from command_receipt"
                            + " where actor=? and farm_id=? and key=? and not exists(select from"
                            + " evidence_retirement r where r.file_id=command_receipt.subject and"
                            + " r.farm_id=command_receipt.farm_id)",
                        u.id(),
                        farm,
                        key)
                .stream()
                .findFirst()
                .orElseThrow(() -> new ApiError(404, "NOT_FOUND"));
    }
}
