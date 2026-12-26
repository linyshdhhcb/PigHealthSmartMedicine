package com.linyi.pighealth.system.mapper;

import com.linyi.pighealth.system.entity.CommandReceiptEntity;

import java.util.*;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface AccessMapper {
    List<Map<String,Object>> findSession(@Param("digest") String digest, @Param("shared") boolean shared);
    String setTrace(@Param("trace") String trace);
    boolean activeNonManager(@Param("farm") UUID farm, @Param("actor") UUID actor);
    List<UUID> lockActiveFarm(@Param("farm") UUID farm, @Param("write") boolean write);
    List<Map<String,Object>> findGrants(@Param("farm") UUID farm, @Param("actor") UUID actor);
    Boolean isWebSession(@Param("session") UUID session, @Param("actor") UUID actor);
    int bindEvidence(@Param("incident") UUID incident, @Param("supplement") UUID supplement,
            @Param("execution") UUID execution, @Param("farm") UUID farm, @Param("file") UUID file, @Param("owner") UUID owner);
    Boolean wasRetired(@Param("farm") UUID farm, @Param("file") UUID file, @Param("actor") UUID actor);
    int insertAudit(@Param("actor") UUID actor, @Param("farm") UUID farm, @Param("action") String action,
            @Param("subject") UUID subject, @Param("reason") String reason, @Param("requestId") UUID requestId);
    List<Map<String,Object>> lockCommand(@Param("lockKey") long lockKey);
    List<CommandReceiptEntity> findReceipt(@Param("actor") UUID actor, @Param("key") UUID key);
    int insertReceipt(@Param("actor") UUID actor, @Param("key") UUID key, @Param("digest") String digest,
            @Param("subject") UUID subject, @Param("farm") UUID farm);
}
