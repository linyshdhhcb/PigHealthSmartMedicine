package com.linyi.pighealth.system.mapper;

import java.util.*;
import java.time.OffsetDateTime;
import com.linyi.pighealth.system.dto.InboxRequests.Query;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface InboxServiceMapper {
    List<Map<String,Object>> findReminderScope(@Param("actor") UUID actor, @Param("notification") UUID notification);
    List<Map<String,Object>> findSuccessors(@Param("farm") UUID farm, @Param("work") UUID work, @Param("actor") UUID actor);
    int insertCaseHandover(@Param("manager") UUID manager, @Param("reason") String reason, @Param("caseId") UUID caseId, @Param("farm") UUID farm, @Param("work") UUID work, @Param("vet") UUID vet);
    int transferCaseOwner(@Param("vet") UUID vet, @Param("caseId") UUID caseId);
    int revokeConsultations(@Param("caseId") UUID caseId);
    int cancelConsultationWork(@Param("caseId") UUID caseId);
    int pausePlans(@Param("caseId") UUID caseId);
    int pauseExecutionTasks(@Param("caseId") UUID caseId);
    int cancelExecutionWork(@Param("caseId") UUID caseId);
    List<Map<String,Object>> findCandidates(@Param("farm") UUID farm);
    List<UUID> findEligible(@Param("farm") UUID farm, @Param("member") UUID member, @Param("role") String role, @Param("pen") UUID pen);
    UUID insertDuty(@Param("farm") UUID farm, @Param("title") String title, @Param("who") UUID who, @Param("role") String role, @Param("pen") UUID pen, @Param("priority") String priority, @Param("dueAt") OffsetDateTime dueAt);
    int reassignDuty(@Param("who") UUID who, @Param("id") UUID id);
    int closeDuty(@Param("status") String status, @Param("reason") String reason, @Param("id") UUID id);
    Boolean canRemind(@Param("actor") UUID actor, @Param("farm") UUID farm, @Param("space") String space,
            @Param("manager") boolean manager, @Param("notification") UUID notification);
    Map<String,Object> counts(@Param("actor") UUID actor, @Param("farm") UUID farm,
            @Param("space") String space, @Param("manager") boolean manager);
    List<Map<String,Object>> findVisible(@Param("actor") UUID actor, @Param("farm") UUID farm,
            @Param("space") String space, @Param("manager") boolean manager, @Param("messages") boolean messages,
            @Param("id") UUID id, @Param("query") Query query, @Param("limit") int limit);
    int markRead(@Param("actor") UUID actor, @Param("farm") UUID farm, @Param("space") String space,
            @Param("manager") boolean manager, @Param("id") UUID id);
    List<Map<String,Object>> lockVisibleDuty(@Param("actor") UUID actor, @Param("farm") UUID farm,
            @Param("space") String space, @Param("manager") boolean manager,
            @Param("reassign") boolean reassign, @Param("id") UUID id, @Param("replay") boolean replay);
}
