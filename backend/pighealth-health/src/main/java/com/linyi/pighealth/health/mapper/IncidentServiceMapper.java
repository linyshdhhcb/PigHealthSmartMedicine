package com.linyi.pighealth.health.mapper;

import com.linyi.pighealth.health.vo.IncidentFileVO;

import java.util.*;
import java.time.OffsetDateTime;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface IncidentServiceMapper {
    int cancelIncidentWork(@Param("farm") UUID farm, @Param("id") UUID id, @Param("work") UUID work, @Param("version") long version);
    int withdrawIncident(@Param("farm") UUID farm, @Param("id") UUID id, @Param("actor") UUID actor);
    int recordWithdrawal(@Param("farm") UUID farm, @Param("id") UUID id, @Param("actor") UUID actor, @Param("reason") String reason);
    int notifyReporter(@Param("work") UUID work, @Param("actor") UUID actor);
    // Transaction-local only; restrict expensive join enumeration for the measured read path.
    String constrainReadPlanning();
    List<Map<String,Object>> findVisibleIncident(@Param("actor") UUID actor, @Param("farm") UUID farm, @Param("manager") boolean manager, @Param("id") UUID id);
    List<Map<String,Object>> findIncidents(@Param("actor") UUID actor, @Param("farm") UUID farm, @Param("manager") boolean manager);
    List<Map<String,Object>> findEvents(@Param("canTriage") boolean canTriage, @Param("mine") boolean mine, @Param("farm") UUID farm, @Param("id") UUID id);
    List<Map<String,Object>> findSupplements(@Param("farm") UUID farm, @Param("id") UUID id);
    List<IncidentFileVO> findFiles(@Param("farm") UUID farm, @Param("id") UUID id);
    UUID insertIncident(@Param("farm") UUID farm, @Param("record") UUID record, @Param("reporter") UUID reporter, @Param("batch") UUID batch, @Param("pen") UUID pen, @Param("house") UUID house, @Param("snapshot") String snapshot, @Param("occurredAt") OffsetDateTime occurredAt, @Param("affected") Integer affected, @Param("unknown") boolean unknown, @Param("discrepancy") String discrepancy, @Param("priority") String priority, @Param("description") String description, @Param("pending") boolean pending);
    int insertIncidentWork(@Param("farm") UUID farm, @Param("id") UUID id, @Param("title") String title, @Param("pen") UUID pen, @Param("priority") String priority, @Param("minutes") int minutes);
    int assignWork(@Param("who") UUID who, @Param("work") UUID work, @Param("version") long version);
    int advanceWorkVersion(@Param("work") UUID work, @Param("version") long version);
    UUID insertSupplement(@Param("farm") UUID farm, @Param("id") UUID id, @Param("author") UUID author, @Param("description") String description);
    int updatePendingAttachment(@Param("pending") boolean pending, @Param("id") UUID id);
    List<Map<String,Object>> notifySupplement(@Param("event") String event, @Param("work") UUID work);
    List<Map<String,Object>> findShifts(@Param("farm") UUID farm);
    List<Map<String,Object>> findVetCandidate(@Param("farm") UUID farm, @Param("member") UUID member);
    UUID insertShift(@Param("farm") UUID farm, @Param("member") UUID member, @Param("start") OffsetDateTime start, @Param("end") OffsetDateTime end);
    int cancelShift(@Param("farm") UUID farm, @Param("id") UUID id, @Param("version") long version);
}
