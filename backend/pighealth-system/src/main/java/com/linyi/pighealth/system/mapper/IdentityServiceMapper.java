package com.linyi.pighealth.system.mapper;

import java.util.*;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface IdentityServiceMapper {
    int bootstrapAdmin(@Param("login") String login, @Param("hash") String hash);
    int registerAccount(@Param("login") String login, @Param("hash") String hash, @Param("trace") UUID trace);
    List<Map<String,Object>> findEnabledAccount(@Param("login") String login);
    Map<String,Object> insertSession(@Param("account") UUID account, @Param("digest") String digest, @Param("device") String device, @Param("channel") String channel, @Param("binding") UUID binding);
    int recordLogin(@Param("actor") UUID actor, @Param("session") UUID session, @Param("trace") UUID trace);
    List<UUID> findChallenge(@Param("digest") String digest);
    int resetPassword(@Param("hash") String hash, @Param("target") UUID target);
    int revokeAccountSessions(@Param("target") UUID target);
    int recordPasswordReset(@Param("actor") UUID actor, @Param("target") UUID target, @Param("trace") UUID trace);
    List<Map<String,Object>> findSpaces(@Param("actor") UUID actor);
    int switchSpace(@Param("space") UUID space, @Param("session") UUID session);
    List<Map<String,Object>> findDevices(@Param("actor") UUID actor);
    int logout(@Param("actor") UUID actor, @Param("session") UUID session);
}
