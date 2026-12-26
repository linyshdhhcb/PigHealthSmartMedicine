package com.linyi.pighealth.knowledge.mapper;

import java.util.*;
import java.time.*;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface DocumentReviewsMapper {
    List<Map<String,Object>> findReviewers(@Param("farm") UUID farm, @Param("id") UUID id, @Param("actor") UUID actor);
    List<UUID> lockRenewalSource(@Param("farm") UUID farm, @Param("id") UUID id);
    int retireExpired(@Param("id") UUID id);
    List<Map<String,Object>> lockReviewRevision(@Param("farm") UUID farm, @Param("id") UUID id);
    List<Map<String,Object>> findReviewerGrant(@Param("reviewer") UUID reviewer, @Param("farm") UUID farm);
    int cancelPriorWork(@Param("id") UUID id);
    int revokeAssignments(@Param("id") UUID id);
    UUID insertAssignment(@Param("farm") UUID farm, @Param("id") UUID id, @Param("reviewer") UUID reviewer, @Param("grant") UUID grant, @Param("actor") UUID actor, @Param("expiry") OffsetDateTime expiry, @Param("renewal") LocalDate renewal, @Param("audience") String audience, @Param("reportDigest") String reportDigest, @Param("manifestDigest") String manifestDigest);
    int markInReview(@Param("id") UUID id);
    int insertReviewWork(@Param("space") String space, @Param("farm") UUID farm, @Param("assignment") UUID assignment, @Param("title") String title, @Param("reviewer") UUID reviewer, @Param("expiry") OffsetDateTime expiry);
    List<Map<String,Object>> findMine(@Param("actor") UUID actor, @Param("space") UUID space);
    List<Map<String,Object>> findAssigned(@Param("actor") UUID actor, @Param("space") UUID space, @Param("id") UUID id);
    List<Map<String,Object>> findArtifact(@Param("revision") UUID revision);
    List<Map<String,Object>> findChunks(@Param("revision") UUID revision);
    List<Map<String,Object>> findAssignmentScope(@Param("id") UUID id, @Param("actor") UUID actor, @Param("space") UUID space);
    List<Map<String,Object>> lockRevision(@Param("revision") UUID revision);
    UUID insertDecision(@Param("id") UUID id, @Param("revision") UUID revision, @Param("decision") String decision, @Param("reason") String reason);
    int setRevisionStatus(@Param("status") String status, @Param("assignment") UUID assignment, @Param("revision") UUID revision);
    int closeWork(@Param("id") UUID id);
}
