package com.linyi.pighealth.farm.mapper;

import java.time.*;
import java.util.*;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface DashboardMapper {
    // Transaction-local only; restrict expensive join enumeration for the measured read path.
    String constrainReadPlanning();
    record Parameters(UUID farm, UUID actor, boolean manager, UUID house, OffsetDateTime start,
            OffsetDateTime end, OffsetDateTime now, String zone, LocalDate first, LocalDate last) {}
    List<Map<String,Object>> farmStatuses();
    List<Map<String,Object>> latestJobs();
    String timezone(@Param("farm") UUID farm);
    OffsetDateTime statementTime();
    List<Map<String,Object>> houses(@Param("q") Parameters q);
    List<Map<String,Object>> trends(@Param("q") Parameters q);
    Long reportCount(@Param("q") Parameters q, @Param("report") String report);
    List<Map<String,Object>> reportItems(@Param("q") Parameters q, @Param("report") String report, @Param("offset") int offset);
    Map<String,Object> inspectionSummary(@Param("q") Parameters q);
    Map<String,Object> incidentSummary(@Param("q") Parameters q);
    Map<String,Object> acceptanceSummary(@Param("q") Parameters q);
    Map<String,Object> reviewSummary(@Param("q") Parameters q);
}
