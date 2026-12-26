package com.linyi.pighealth.clinical.mapper;

import com.linyi.pighealth.clinical.vo.ReviewCoverage;
import java.util.*;
import java.time.*;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface PrescriptionServiceMapper {
    List<ReviewCoverage> reviewCoverage(@Param("farm") UUID farm);
    List<Map<String,Object>> findVisiblePrescriptions(@Param("actor") UUID actor, @Param("farm") UUID farm, @Param("id") UUID id);
    List<Map<String,Object>> findReviewerCandidates(@Param("id") UUID id);
    List<Map<String,Object>> findDraftTarget(@Param("confirmation") UUID confirmation, @Param("pen") UUID pen, @Param("version") long version, @Param("member") UUID member, @Param("farm") UUID farm, @Param("caseId") UUID caseId, @Param("actor") UUID actor, @Param("incident") UUID incident);
    Boolean noOpenPrescription(@Param("caseId") UUID caseId, @Param("incident") UUID incident);
    UUID insertPrescription(@Param("farm") UUID farm, @Param("caseId") UUID caseId, @Param("round") UUID round, @Param("incident") UUID incident, @Param("confirmation") UUID confirmation, @Param("version") long version, @Param("author") UUID author, @Param("worker") UUID worker, @Param("basis") String basis, @Param("restrictions") String restrictions, @Param("validUntil") OffsetDateTime validUntil, @Param("pen") UUID pen, @Param("snapshot") String snapshot);
    int insertLine(@Param("farm") UUID farm, @Param("id") UUID id, @Param("requirements") String requirements, @Param("medicine") UUID medicine);
    int bumpCaseVersion(@Param("caseId") UUID caseId);
    List<Map<String,Object>> notifyCase(@Param("event") String event, @Param("caseId") UUID caseId);
    int upsertPrescriptionWork(@Param("farm") UUID farm, @Param("kind") String kind, @Param("id") UUID id, @Param("title") String title, @Param("actor") UUID actor, @Param("role") String role, @Param("pen") UUID pen, @Param("due") java.sql.Timestamp due);
    int finishWork(@Param("status") String status, @Param("id") UUID id);
    List<UUID> findMedicineIds(@Param("prescription") UUID prescription);
    int insertLot(@Param("prescription") UUID prescription, @Param("medicine") UUID medicine, @Param("lot") String lot);
    List<UUID> lockMedicines(@Param("farm") UUID farm, @Param("id") UUID id);
    List<Map<String,Object>> lockPrescription(@Param("farm") UUID farm, @Param("id") UUID id);
    List<Map<String,Object>> findPrescriptionState(@Param("farm") UUID farm, @Param("id") UUID id);
    List<UUID> findCustodian(@Param("id") UUID id, @Param("actor") UUID actor);
    List<Map<String,Object>> findReviewer(@Param("farm") UUID farm, @Param("member") UUID member, @Param("pen") UUID pen);
    int insertReview(@Param("farm") UUID farm, @Param("id") UUID id, @Param("author") UUID author, @Param("reviewer") UUID reviewer, @Param("decision") String decision, @Param("reason") String reason);
    Boolean checkReviewTime(@Param("time") OffsetDateTime time, @Param("id") UUID id);
    int insertEvent(@Param("farm") UUID farm, @Param("id") UUID id, @Param("actor") UUID actor, @Param("action") String action, @Param("evidence") String evidence, @Param("time") OffsetDateTime time);
    int transitionPrescription(@Param("next") String next, @Param("reviewer") UUID reviewer, @Param("reason") String reason, @Param("id") UUID id);
}
