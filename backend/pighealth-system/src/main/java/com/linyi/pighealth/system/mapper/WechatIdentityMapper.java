package com.linyi.pighealth.system.mapper;

import java.util.*;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface WechatIdentityMapper {
    List<Map<String,Object>> findBoundIdentity(@Param("appId") String appId, @Param("digest") String digest);
    List<UUID> insertBinding(@Param("account") UUID account, @Param("appId") String appId, @Param("digest") String digest);
    int recordBindingAudit(@Param("account") UUID account, @Param("binding") UUID binding, @Param("trace") UUID trace);
    List<Map<String,Object>> findBindings(@Param("account") UUID account);
    int revokeBinding(@Param("id") UUID id, @Param("account") UUID account);
    int revokeSessions(@Param("binding") UUID binding);
    List<Map<String,Object>> findReceipt(@Param("actor") UUID actor, @Param("farm") UUID farm, @Param("key") UUID key);
}
