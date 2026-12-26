package com.linyi.pighealth.system.mapper;

import java.util.*;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface WechatIdentityMapper {
    UUID binding(@Param("session") UUID session,@Param("account") UUID account,@Param("farm") UUID farm,
            @Param("epoch") long epoch,@Param("app") String app,@Param("digest") String digest);
    int authorize(@Param("binding") UUID binding,@Param("session") UUID session,@Param("farm") UUID farm,
            @Param("epoch") long epoch,@Param("template") String template,@Param("envelope") String envelope);
    int invalidate();
    com.linyi.pighealth.system.vo.WechatAttempt take(@Param("template") String template,@Param("app") String app);
    int finish(@Param("notification") UUID notification,@Param("state") String state);
    List<Map<String,Object>> findBoundIdentity(@Param("appId") String appId, @Param("digest") String digest);
    List<UUID> insertBinding(@Param("account") UUID account, @Param("appId") String appId, @Param("digest") String digest);
    int recordBindingAudit(@Param("account") UUID account, @Param("binding") UUID binding, @Param("trace") UUID trace);
    List<Map<String,Object>> findBindings(@Param("account") UUID account);
    int revokeBinding(@Param("id") UUID id, @Param("account") UUID account);
    int revokeSessions(@Param("binding") UUID binding);
    List<Map<String,Object>> findReceipt(@Param("actor") UUID actor, @Param("farm") UUID farm, @Param("key") UUID key);
}
