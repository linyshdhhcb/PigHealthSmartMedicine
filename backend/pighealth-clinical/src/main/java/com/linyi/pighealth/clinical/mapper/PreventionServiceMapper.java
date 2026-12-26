package com.linyi.pighealth.clinical.mapper;

import com.linyi.pighealth.clinical.entity.PreventionTargetEntity;

import java.util.*;
import java.time.*;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface PreventionServiceMapper {
    List<Map<String,Object>> findTargets(@Param("actor") UUID actor, @Param("manager") boolean manager, @Param("farm") UUID farm, @Param("id") UUID id);
    List<Map<String,Object>> findHandovers(@Param("farm") UUID farm, @Param("plan") UUID plan,
            @Param("manager") boolean manager);
    List<Map<String,Object>> findTargetHistory(@Param("id") UUID id, @Param("privileged") boolean privileged, @Param("actor") UUID actor, @Param("revision") int revision);
    List<UUID> findEligiblePens(@Param("id") UUID id, @Param("actor") UUID actor);
    List<Map<String,Object>> findWorkers(@Param("id") UUID id);
    List<Map<String,Object>> findSuccessors(@Param("plan") UUID plan, @Param("actor") UUID actor);
    List<Map<String,Object>> lockPlan(@Param("farm") UUID farm, @Param("id") UUID id);
    List<PreventionTargetEntity> lockOpenTargets(@Param("id") UUID id);
    List<UUID> findSuccessorCandidate(@Param("farm") UUID farm, @Param("id") UUID id, @Param("member") UUID member, @Param("manager") UUID manager);
    int insertHandover(@Param("farm") UUID farm, @Param("id") UUID id, @Param("previous") UUID previous, @Param("next") UUID next, @Param("manager") UUID manager, @Param("reason") String reason, @Param("version") long version);
    int transferOwner(@Param("next") UUID next, @Param("id") UUID id);
    int holdTargets(@Param("id") UUID id);
    Boolean hasVetArea(@Param("farm") UUID farm, @Param("pen") UUID pen, @Param("actor") UUID actor);
    Boolean hasCurrentPosition(@Param("farm") UUID farm, @Param("batch") UUID batch, @Param("pen") UUID pen, @Param("count") int count, @Param("version") long version);
    Boolean hasOverlappingTarget(@Param("farm") UUID farm, @Param("batch") UUID batch, @Param("pen") UUID pen, @Param("title") String title, @Param("end") OffsetDateTime end, @Param("start") OffsetDateTime start, @Param("current") UUID current);
    Boolean hasValidPrescription(@Param("prescription") UUID prescription, @Param("farm") UUID farm, @Param("batch") UUID batch, @Param("pen") UUID pen, @Param("actor") UUID actor, @Param("version") long version, @Param("end") OffsetDateTime end);
    Boolean hasUsedPrescription(@Param("prescription") UUID prescription);
    Boolean hasPlanCode(@Param("farm") UUID farm, @Param("batch") UUID batch, @Param("code") String code);
    UUID insertPlan(@Param("farm") UUID farm, @Param("batch") UUID batch, @Param("code") String code, @Param("title") String title, @Param("review") String review, @Param("actor") UUID actor, @Param("medicated") boolean medicated);
    int insertTarget(@Param("farm") UUID farm, @Param("id") UUID id, @Param("pen") UUID pen, @Param("version") long version, @Param("count") int count, @Param("start") OffsetDateTime start, @Param("end") OffsetDateTime end, @Param("prescription") UUID prescription);
    int routeWork(@Param("role") String role, @Param("actor") UUID actor, @Param("id") UUID id);
    List<Map<String,Object>> findOwnedPlan(@Param("farm") UUID farm, @Param("id") UUID id, @Param("actor") UUID actor);
    List<Map<String,Object>> findPlanTargets(@Param("id") UUID id);
    int updatePlanStatus(@Param("status") String status, @Param("id") UUID id);
    int updatePlanTargets(@Param("status") String status, @Param("reason") String reason, @Param("id") UUID id);
    List<Map<String,Object>> lockTarget(@Param("farm") UUID farm, @Param("id") UUID id);
    List<Map<String,Object>> findTargetState(@Param("farm") UUID farm, @Param("id") UUID id);
    Boolean hasWorkerArea(@Param("actor") UUID actor, @Param("pen") UUID pen);
    List<Map<String,Object>> findWorker(@Param("farm") UUID farm, @Param("member") UUID member, @Param("pen") UUID pen);
    Boolean hasWorkerPrescription(@Param("prescription") UUID prescription, @Param("worker") UUID worker);
    int assignTarget(@Param("worker") UUID worker, @Param("id") UUID id);
    int insertAssignment(@Param("farm") UUID farm, @Param("id") UUID id, @Param("revision") int revision, @Param("actor") UUID actor, @Param("worker") UUID worker);
    Boolean hasAssignmentTime(@Param("id") UUID id, @Param("when") OffsetDateTime when);
    Boolean hasPrescriptionExecution(@Param("prescription") UUID prescription, @Param("actor") UUID actor, @Param("when") OffsetDateTime when);
    int insertExecution(@Param("farm") UUID farm, @Param("id") UUID id, @Param("revision") int revision, @Param("actor") UUID actor, @Param("completed") int completed, @Param("reason") String reason, @Param("when") OffsetDateTime when);
    int updateCompletion(@Param("completed") int completed, @Param("status") String status, @Param("reason") String reason, @Param("id") UUID id);
    Boolean hasEligiblePosition(@Param("id") UUID id, @Param("actor") UUID actor, @Param("pen") UUID pen);
    int rescheduleTarget(@Param("pen") UUID pen, @Param("version") long version, @Param("start") OffsetDateTime start, @Param("end") OffsetDateTime end, @Param("prescription") UUID prescription, @Param("reason") String reason, @Param("id") UUID id);
    int reviewTarget(@Param("status") String status, @Param("note") String note, @Param("cancel") boolean cancel, @Param("id") UUID id);
    int closeWork(@Param("status") String status, @Param("id") UUID id);
    int closePlanWhenFinished(@Param("plan") UUID plan);
    String setTrace(@Param("trace") String trace);
    List<Map<String,Object>> lockBlockedTargets();
    int holdTarget(@Param("reason") String reason, @Param("id") UUID id);
    int insertHoldAudit(@Param("farm") UUID farm, @Param("id") UUID id, @Param("reason") String reason, @Param("trace") UUID trace);
}
