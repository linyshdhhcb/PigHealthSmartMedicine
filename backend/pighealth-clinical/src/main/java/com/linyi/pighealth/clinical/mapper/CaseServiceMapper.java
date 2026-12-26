package com.linyi.pighealth.clinical.mapper;

import java.util.*;
import java.time.*;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface CaseServiceMapper {
    List<com.linyi.pighealth.clinical.vo.CaseHistory.Related> findRelated(
            @Param("farm") UUID farm, @Param("actor") UUID actor, @Param("id") UUID id);
    List<com.linyi.pighealth.clinical.vo.CaseHistory.Execution> findExecutionHistory(
            @Param("farm") UUID farm, @Param("id") UUID id);
    List<Map<String,Object>> findCases(@Param("actor") UUID actor, @Param("farm") UUID farm);
    List<Map<String,Object>> findOwnerAccess(@Param("farm") UUID farm, @Param("id") UUID id, @Param("actor") UUID actor);
    List<Map<String,Object>> findConsultAccess(@Param("farm") UUID farm, @Param("id") UUID id, @Param("invitation") UUID invitation, @Param("actor") UUID actor);
    List<Map<String,Object>> findCaseDetail(@Param("actor") UUID actor, @Param("farm") UUID farm, @Param("id") UUID id);
    List<Map<String,Object>> findRounds(@Param("id") UUID id);
    List<Map<String,Object>> findReviews(@Param("id") UUID id);
    List<Map<String,Object>> findTasks(@Param("id") UUID id);
    List<Map<String,Object>> findSources(@Param("id") UUID id);
    List<Map<String,Object>> findFiles(@Param("id") UUID id);
    List<Map<String,Object>> findAnimals(@Param("actor") UUID actor, @Param("id") UUID id, @Param("farm") UUID farm);
    List<Map<String,Object>> findNotes(@Param("owner") boolean owner, @Param("actor") UUID actor, @Param("id") UUID id);
    List<Map<String,Object>> findConsultations(@Param("id") UUID id, @Param("owner") boolean owner, @Param("actor") UUID actor);
    List<Map<String,Object>> findPlans(@Param("id") UUID id, @Param("owner") boolean owner);
    List<Map<String,Object>> findPlanSteps(@Param("id") UUID id, @Param("owner") boolean owner);
    List<Map<String,Object>> findPositions(@Param("id") UUID id, @Param("actor") UUID actor);
    List<Map<String,Object>> findPeople(@Param("farm") UUID farm, @Param("actor") UUID actor, @Param("id") UUID id);
    List<Map<String,Object>> findCaseForAdoption(@Param("actor") UUID actor, @Param("farm") UUID farm, @Param("id") UUID id);
    List<Map<String,Object>> findAdoptableSource(@Param("message") UUID message, @Param("id") UUID id, @Param("round") UUID round, @Param("owner") UUID owner, @Param("farm") UUID farm);
    List<UUID> lockCitationDocuments(@Param("message") UUID message);
    List<String> findVisibleCitations(@Param("session") UUID session, @Param("actor") UUID actor, @Param("farm") UUID farm, @Param("context") long context, @Param("message") UUID message);
    Integer countCitations(@Param("message") UUID message);
    UUID insertAiNote(@Param("farm") UUID farm, @Param("id") UUID id, @Param("round") UUID round, @Param("actor") UUID actor, @Param("body") String body);
    UUID insertAdoption(@Param("farm") UUID farm, @Param("id") UUID id, @Param("round") UUID round, @Param("note") UUID note, @Param("message") UUID message, @Param("evidence") String[] evidence, @Param("actor") UUID actor);
    int bumpCaseVersion(@Param("id") UUID id, @Param("version") Long version);
    List<Map<String,Object>> findOriginalConsultation(@Param("farm") UUID farm, @Param("id") UUID id, @Param("invitation") UUID invitation, @Param("actor") UUID actor);
    List<Map<String,Object>> findCaseForChange(@Param("actor") UUID actor, @Param("farm") UUID farm, @Param("id") UUID id);
    UUID insertNote(@Param("farm") UUID farm, @Param("id") UUID id, @Param("round") UUID round, @Param("kind") String kind, @Param("actor") UUID actor, @Param("body") String body, @Param("consult") UUID consult);
    int completeConsultWork(@Param("consult") UUID consult);
    List<Map<String,Object>> notifyCaseOpinion(@Param("event") String event, @Param("id") UUID id);
    List<Map<String,Object>> findConsultCandidate(@Param("farm") UUID farm, @Param("member") UUID member, @Param("actor") UUID actor);
    Boolean noActiveConsult(@Param("id") UUID id, @Param("vet") UUID vet);
    UUID insertConsultation(@Param("farm") UUID farm, @Param("id") UUID id, @Param("vet") UUID vet, @Param("purpose") String purpose, @Param("expires") OffsetDateTime expires);
    int insertConsultGrants(@Param("consult") UUID consult, @Param("farm") UUID farm, @Param("vet") UUID vet);
    int insertConsultWork(@Param("farm") UUID farm, @Param("consult") UUID consult, @Param("vet") UUID vet, @Param("expires") OffsetDateTime expires);
    int revokeConsult(@Param("consult") UUID consult, @Param("id") UUID id);
    int cancelConsultWork(@Param("consult") UUID consult);
    List<Map<String,Object>> findPlanSource(@Param("id") UUID id, @Param("actor") UUID actor, @Param("incident") UUID incident, @Param("pen") UUID pen, @Param("version") Long version);
    List<Map<String,Object>> findWorker(@Param("farm") UUID farm, @Param("pen") UUID pen, @Param("member") UUID member);
    List<Map<String,Object>> findAdditionalWorker(@Param("farm") UUID farm, @Param("pen") UUID pen, @Param("member") UUID member);
    List<Map<String,Object>> findConfirmation(@Param("round") UUID round);
    Integer nextRevision(@Param("id") UUID id);
    int supersedeDraft(@Param("id") UUID id);
    UUID insertPlan(@Param("farm") UUID farm, @Param("id") UUID id, @Param("round") UUID round, @Param("revision") int revision, @Param("incident") UUID incident, @Param("locationVersion") Long locationVersion, @Param("confirmation") UUID confirmation, @Param("content") String content, @Param("feedback") String feedback, @Param("worker") UUID worker, @Param("due") OffsetDateTime due, @Param("followUp") OffsetDateTime followUp, @Param("reason") String reason, @Param("targetPen") UUID targetPen, @Param("snapshot") String snapshot);
    int insertFirstStep(@Param("plan") UUID plan);
    int insertAdditionalStep(@Param("farm") UUID farm, @Param("plan") UUID plan, @Param("ordinal") int ordinal, @Param("content") String content, @Param("feedback") String feedback, @Param("executor") UUID executor, @Param("due") OffsetDateTime due);
    List<Map<String,Object>> lockCarePlan(@Param("farm") UUID farm, @Param("plan") UUID plan, @Param("actor") UUID actor);
    int discardDraft(@Param("plan") UUID plan);
    Boolean checkPlan(@Param("plan") UUID plan, @Param("actor") UUID actor);
    int setPlanStatus(@Param("status") String status, @Param("plan") UUID plan);
    int resumeTasks(@Param("plan") UUID plan);
    int reopenTaskWork(@Param("plan") UUID plan);
    List<UUID> findActivePlans(@Param("id") UUID id);
    int supersedePrevious(@Param("id") UUID id);
    int signPlan(@Param("actor") UUID actor, @Param("plan") UUID plan);
    int insertTasksAndWork(@Param("plan") UUID plan, @Param("title") String title, @Param("pen") UUID pen);
    int updateCaseWork(@Param("title") String title, @Param("due") java.sql.Timestamp due, @Param("id") UUID id);
    int stopExecution(@Param("replace") boolean replace, @Param("plan") UUID plan);
    int stopExecutionWork(@Param("plan") UUID plan);
}
