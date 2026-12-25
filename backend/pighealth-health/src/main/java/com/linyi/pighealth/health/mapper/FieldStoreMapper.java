package com.linyi.pighealth.health.mapper;

import java.util.*;
import java.time.OffsetDateTime;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface FieldStoreMapper {
    List<Integer> findArea(@Param("farm") UUID farm, @Param("actor") UUID actor, @Param("pen") UUID pen, @Param("role") String role);
    List<Map<String,Object>> findObservedInterval(@Param("farm") UUID farm, @Param("batch") UUID batch, @Param("pen") UUID pen, @Param("observed") OffsetDateTime observed);
    List<Map<String,Object>> findSubmission(@Param("payload") String payload, @Param("farm") UUID farm, @Param("actor") UUID actor, @Param("clientId") UUID clientId);
    int insertSubmission(@Param("farm") UUID farm, @Param("actor") UUID actor, @Param("clientId") UUID clientId, @Param("payload") String payload, @Param("id") UUID id);
    List<Map<String,Object>> findCandidate(@Param("farm") UUID farm, @Param("member") UUID member, @Param("pen") UUID pen, @Param("role") String role);
    List<Map<String,Object>> findPosition(@Param("farm") UUID farm, @Param("batch") UUID batch, @Param("pen") UUID pen);
}
