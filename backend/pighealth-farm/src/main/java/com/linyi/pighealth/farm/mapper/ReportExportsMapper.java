package com.linyi.pighealth.farm.mapper;

import java.util.*;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface ReportExportsMapper {
    List<Map<String,Object>> findPermissions();
    List<Map<String,Object>> lockGrant(@Param("grant") UUID grant);
    List<UUID> insertPermission(@Param("grant") UUID grant, @Param("actor") UUID actor);
    int revokePermission(@Param("grant") UUID grant, @Param("permission") UUID permission);
    List<UUID> lockAllowedPermission(@Param("farm") UUID farm, @Param("actor") UUID actor);
    List<UUID> findEnabledPermission(@Param("farm") UUID farm, @Param("actor") UUID actor);
    List<Map<String,Object>> findExports(@Param("actor") UUID actor, @Param("farm") UUID farm);
    UUID insertExport(@Param("actor") UUID actor, @Param("farm") UUID farm, @Param("permission") UUID permission, @Param("filters") String filters);
    List<String> lockExport(@Param("id") UUID id, @Param("actor") UUID actor, @Param("farm") UUID farm, @Param("permission") UUID permission, @Param("state") String state);
    List<UUID> findReadyExport(@Param("id") UUID id, @Param("actor") UUID actor);
    UUID insertExportObject(@Param("id") UUID id);
    int publishExportObject(@Param("digest") String digest, @Param("size") int size, @Param("object") UUID object, @Param("id") UUID id);
    int markExportReady(@Param("id") UUID id);
    List<Map<String,Object>> findExportObject(@Param("id") UUID id);
}
