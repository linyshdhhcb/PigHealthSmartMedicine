package com.linyi.pighealth.system.service;

import com.linyi.pighealth.system.exception.ApiError;
import com.linyi.pighealth.system.integration.WechatGateway;
import com.linyi.pighealth.system.security.Access;

import static com.linyi.pighealth.system.exception.ApiError.*;

import com.linyi.pighealth.system.mapper.WechatIdentityMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

@Service
@Transactional
public class WechatIdentity {
    private final IdentityService identity;
    private final Access access;
    private final WechatIdentityMapper mapper;

    public WechatIdentity(IdentityService identity, Access access, WechatIdentityMapper mapper) {
        this.identity = identity;
        this.access = access;
        this.mapper = mapper;
    }

    public Object login(WechatGateway.Subject subject, String name, String password, boolean bind) {
        if (bind) {
            UUID actor = identity.verify(name, password);
            bindTo(subject, actor);
        }
        var record =
                mapper.findBoundIdentity(subject.appId(), subject.digest())
                        .stream()
                        .findFirst()
                        .orElseThrow(() -> new ApiError(401, "WECHAT_NOT_BOUND"));
        return identity.issue((UUID) record.get("account_id"), "微信小程序", (UUID) record.get("id"));
    }

    private UUID bindTo(WechatGateway.Subject subject, UUID account) {
        var id =
                mapper.insertBinding(account, subject.appId(), subject.digest())
                        .stream()
                        .findFirst()
                        .orElseThrow(() -> new ApiError(409, "WECHAT_ALREADY_BOUND"));
        mapper.recordBindingAudit(account, id, access.trace());
        return id;
    }

    public UUID bind(WechatGateway gateway, String code) {
        var u = access.current();
        access.requireWeb(u);
        return bindTo(gateway.exchange(code), u.id());
    }

    public Object list() {
        var u = access.current();
        return mapper.findBindings(u.id());
    }

    public void unlink(UUID id) {
        var u = access.current();
        require(
                mapper.revokeBinding(id, u.id())
                        == 1,
                404,
                "NOT_FOUND");
        mapper.revokeSessions(id);
        access.audit(u, null, "WECHAT_UNBIND", id, null);
    }

    public Object receipt(UUID farm, UUID key) {
        var u = access.farm(farm, false).user();
        return mapper.findReceipt(u.id(), farm, key)
                .stream()
                .findFirst()
                .orElseThrow(() -> new ApiError(404, "NOT_FOUND"));
    }
}
