package com.linyi.pighealth.clinical.mapper;

import com.linyi.pighealth.clinical.vo.ClaimWinnerVO;
import com.linyi.pighealth.clinical.vo.OpenCaseVO;

import java.util.*;
import java.time.*;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface TriageServiceMapper {
    List<OpenCaseVO> findOpenCases(@Param("farm") UUID farm, @Param("user") UUID user);
    List<UUID> lockIncidentWork(@Param("farm") UUID farm, @Param("id") UUID id);
    List<Map<String,Object>> findTriageSource(@Param("farm") UUID farm, @Param("id") UUID id);
    List<ClaimWinnerVO> findConflictWinner(@Param("farm") UUID farm, @Param("id") UUID id,
                                         @Param("work") UUID work, @Param("actor") UUID actor);
    List<UUID> findDutyActor(@Param("farm") UUID farm, @Param("pen") UUID pen, @Param("actor") UUID actor);
    List<UUID> findTriageActor(@Param("farm") UUID farm, @Param("id") UUID id, @Param("actor") UUID actor);
    List<UUID> findDuplicateTarget(@Param("farm") UUID farm, @Param("target") UUID target, @Param("actor") UUID actor, @Param("id") UUID id);
    Boolean hasNoDuplicates(@Param("id") UUID id);
    int transitionIncident(@Param("status") String status, @Param("target") UUID target, @Param("feedback") String feedback, @Param("claim") boolean claim, @Param("done") boolean done, @Param("id") UUID id);
    int cancelInfoWork(@Param("id") UUID id);
    int routeWork(@Param("status") String status, @Param("done") boolean done, @Param("assignee") UUID assignee, @Param("queue") String queue, @Param("round") int round, @Param("work") UUID work);
    int insertEvent(@Param("farm") UUID farm, @Param("id") UUID id, @Param("actor") UUID actor, @Param("action") String action, @Param("note") String note, @Param("feedback") String feedback);
    List<Map<String,Object>> findReplyCandidates(@Param("farm") UUID farm, @Param("pen") UUID pen, @Param("replace") boolean replace, @Param("member") UUID member, @Param("reporter") UUID reporter);
    Boolean isSupervisor(@Param("farm") UUID farm, @Param("reporter") UUID reporter);
    int createInfoWork(@Param("assignee") UUID assignee, @Param("queue") String queue, @Param("role") String role, @Param("pen") UUID pen, @Param("id") UUID id);
    UUID insertCase(@Param("farm") UUID farm, @Param("actor") UUID actor);
    UUID insertRound(@Param("farm") UUID farm, @Param("caseId") UUID caseId);
    int setRound(@Param("round") UUID round, @Param("caseId") UUID caseId);
    List<UUID> findOwnedOpenCase(@Param("farm") UUID farm, @Param("caseId") UUID caseId, @Param("actor") UUID actor);
    int touchCase(@Param("caseId") UUID caseId);
    int insertCaseIncident(@Param("farm") UUID farm, @Param("caseId") UUID caseId, @Param("id") UUID id);
}
