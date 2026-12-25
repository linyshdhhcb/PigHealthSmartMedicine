package com.linyi.pighealth.health.mapper;

import java.util.*;
import java.time.OffsetDateTime;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface InspectionServiceMapper {
    List<Map<String,Object>> findPlans(@Param("farm") UUID farm);
    UUID insertPlan(@Param("name") String name, @Param("batch") UUID batch, @Param("pen") UUID pen, @Param("member") UUID member, @Param("checks") String checks, @Param("cadence") int cadence, @Param("deadline") int deadline, @Param("firstAt") OffsetDateTime firstAt, @Param("farm") UUID farm);
    List<Map<String,Object>> lockPlan(@Param("farm") UUID farm, @Param("id") UUID id);
    OffsetDateTime resolveSlot(@Param("firstAt") OffsetDateTime firstAt, @Param("id") UUID id);
    List<Integer> findIssuedSlots(@Param("farm") UUID farm, @Param("series") UUID series, @Param("slot") OffsetDateTime slot);
    int finishPlan(@Param("id") UUID id);
    UUID insertRevision(@Param("farm") UUID farm, @Param("name") String name, @Param("batch") UUID batch, @Param("pen") UUID pen, @Param("member") UUID member, @Param("checks") String checks, @Param("timezone") String timezone, @Param("cadence") int cadence, @Param("deadline") int deadline, @Param("slot") OffsetDateTime slot, @Param("status") String status, @Param("previous") UUID previous, @Param("series") UUID series, @Param("revision") int revision, @Param("reason") String reason, @Param("actor") UUID actor);
    List<Map<String,Object>> findPlan(@Param("farm") UUID farm, @Param("id") UUID id);
    int updatePlanState(@Param("status") String status, @Param("pause") boolean pause, @Param("id") UUID id, @Param("farm") UUID farm, @Param("previous") String previous, @Param("version") long version);
    List<Map<String,Object>> findTasks(@Param("farm") UUID farm, @Param("manager") boolean manager, @Param("actor") UUID actor);
    int resetTaskLocation(@Param("version") long version, @Param("id") UUID id);
    int reassignWork(@Param("next") UUID next, @Param("work") UUID work);
    int updateTaskState(@Param("status") String status, @Param("id") UUID id);
    int bumpWorkVersion(@Param("work") UUID work);
    int cancelWork(@Param("reason") String reason, @Param("work") UUID work);
    List<Map<String,Object>> lockTask(@Param("farm") UUID farm, @Param("id") UUID id);
}
