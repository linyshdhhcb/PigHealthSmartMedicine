package com.linyi.pighealth.clinical.mapper;

import java.util.*;
import java.time.*;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface FollowUpServiceMapper {
    List<Map<String,Object>> findOwnedCase(@Param("farm") UUID farm, @Param("id") UUID id, @Param("owner") UUID owner);
    int bumpCaseVersion(@Param("id") UUID id, @Param("version") long version);
    UUID insertRound(@Param("farm") UUID farm, @Param("id") UUID id, @Param("round") int round, @Param("reason") String reason);
    int switchRound(@Param("round") UUID round, @Param("id") UUID id);
    Boolean noOpenPrescription(@Param("id") UUID id);
    Boolean noRemainingTasks(@Param("id") UUID id);
    Boolean noPendingHistory(@Param("id") UUID id);
    int notifyRequestedReview(@Param("farm") UUID farm, @Param("id") UUID id);
    UUID insertFollowUp(@Param("farm") UUID farm, @Param("id") UUID id, @Param("round") UUID round, @Param("author") UUID author, @Param("findings") String findings, @Param("remaining") String remaining, @Param("steps") String steps, @Param("decision") String decision, @Param("version") long version);
    int closeRound(@Param("conclusion") String conclusion, @Param("summary") String summary, @Param("round") UUID round);
    int closeCaseWork(@Param("id") UUID id);
    int cancelConsultWork(@Param("id") UUID id);
    int revokeConsults(@Param("id") UUID id);
    int reopenAssessment(@Param("id") UUID id);
    int notifyReporters(@Param("event") String event, @Param("id") UUID id);
}
