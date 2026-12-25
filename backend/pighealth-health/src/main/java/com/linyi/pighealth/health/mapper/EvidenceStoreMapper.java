package com.linyi.pighealth.health.mapper;

import com.linyi.pighealth.health.entity.HealthFileEntity;

import java.util.*;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface EvidenceStoreMapper {
    int insertFile(@Param("id") UUID id, @Param("farm") UUID farm, @Param("owner") UUID owner, @Param("digest") String digest, @Param("size") int size, @Param("type") String type);
    List<UUID> findUploadedFile(@Param("farm") UUID farm, @Param("id") UUID id, @Param("owner") UUID owner);
    List<HealthFileEntity> findFile(@Param("farm") UUID farm, @Param("id") UUID id);
    Boolean isConsultationFile(@Param("farm") UUID farm, @Param("actor") UUID actor, @Param("incident") UUID incident);
    Boolean isExecutionActor(@Param("execution") UUID execution, @Param("farm") UUID farm, @Param("actor") UUID actor);
}
