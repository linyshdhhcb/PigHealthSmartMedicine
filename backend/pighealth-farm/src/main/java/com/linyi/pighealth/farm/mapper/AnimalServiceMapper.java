package com.linyi.pighealth.farm.mapper;

import java.util.*;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface AnimalServiceMapper {
    List<com.linyi.pighealth.farm.vo.WeightPoint> weights(@Param("farm") UUID farm, @Param("id") UUID id,
            @Param("manager") boolean manager, @Param("actor") UUID actor);
    UUID weigh(@Param("farm") UUID farm, @Param("id") UUID id, @Param("version") long version,
            @Param("actor") UUID actor, @Param("input") com.linyi.pighealth.farm.dto.AnimalRequests.Weight input);
    List<Map<String,Object>> findAnimals(@Param("farm") UUID farm, @Param("id") UUID id, @Param("manager") boolean manager, @Param("actor") UUID actor);
    List<Map<String,Object>> findHistory(@Param("farm") UUID farm, @Param("id") UUID id, @Param("manager") boolean manager, @Param("actor") UUID actor);
    List<Map<String,Object>> findCases(@Param("actor") UUID actor, @Param("farm") UUID farm, @Param("id") UUID id, @Param("manager") boolean manager);
    List<Map<String,Object>> findCandidates(@Param("farm") UUID farm, @Param("actor") UUID actor, @Param("id") UUID id);
    List<Integer> checkCapacity(@Param("farm") UUID farm, @Param("batch") UUID batch, @Param("pen") UUID pen, @Param("version") long version);
    List<UUID> insertAnimal(@Param("farm") UUID farm, @Param("tag") String tag);
    int insertAssignment(@Param("farm") UUID farm, @Param("id") UUID id, @Param("batch") UUID batch, @Param("pen") UUID pen);
    List<Integer> checkVetAccess(@Param("farm") UUID farm, @Param("id") UUID id, @Param("actor") UUID actor);
    List<UUID> findCaseAssignment(@Param("farm") UUID farm, @Param("actor") UUID actor, @Param("id") UUID id, @Param("caseId") UUID caseId, @Param("incident") UUID incident);
    List<Integer> checkVersion(@Param("id") UUID id, @Param("version") long version);
    List<UUID> linkCase(@Param("farm") UUID farm, @Param("id") UUID id, @Param("assignment") UUID assignment, @Param("caseId") UUID caseId, @Param("incident") UUID incident, @Param("actor") UUID actor);
    int incrementVersion(@Param("id") UUID id);
}
