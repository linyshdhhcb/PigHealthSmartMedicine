package com.linyi.pighealth.clinical.mapper;

import java.util.*;
import java.time.*;
import java.math.BigDecimal;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface ExecutionServiceMapper {
    List<Map<String,Object>> findTasks(@Param("actor") UUID actor, @Param("manager") boolean manager, @Param("farm") UUID farm);
    List<Map<String,Object>> findTask(@Param("actor") UUID actor, @Param("manager") boolean manager, @Param("farm") UUID farm, @Param("id") UUID id);
    List<Map<String,Object>> findRecords(@Param("clinical") boolean clinical, @Param("id") UUID id);
    List<Map<String,Object>> findFiles(@Param("id") UUID id);
    List<Map<String,Object>> findWorkerCandidates(@Param("farm") UUID farm, @Param("pen") UUID pen);
    Map<String,Object> lockTask(@Param("id") UUID id);
    int verifyRecord(@Param("actor") UUID actor, @Param("note") String note, @Param("task") UUID task, @Param("record") UUID record);
    UUID insertExecutionRecord(@Param("farm") UUID farm, @Param("id") UUID id, @Param("actor") UUID actor, @Param("event") String event, @Param("occurred") OffsetDateTime occurred, @Param("result") String result, @Param("completed") String completed, @Param("actual") String actual, @Param("verification") String verification);
    List<Map<String,Object>> deliverCaseWork(@Param("event") String event, @Param("caseId") UUID caseId);
    int notifySupervisor(@Param("event") String event, @Param("work") UUID work);
    int updateTaskStatus(@Param("status") String status, @Param("id") UUID id);
    int assignWork(@Param("work") UUID work, @Param("member") UUID member);
    int closeWork(@Param("status") String status, @Param("work") UUID work);
    int finishPlan(@Param("plan") UUID plan);
    int bumpWorkVersion(@Param("work") UUID work);
    int bumpCaseVersion(@Param("caseId") UUID caseId);
}
