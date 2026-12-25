package com.linyi.pighealth.health.mapper;

import java.util.*;
import java.time.OffsetDateTime;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface RecordServiceMapper {
    List<Map<String,Object>> findRecords(@Param("manager") boolean manager, @Param("farm") UUID farm, @Param("actor") UUID actor);
    Integer checklistLength(@Param("checklist") String checklist);
    UUID insertRecord(@Param("farm") UUID farm, @Param("task") UUID task, @Param("author") UUID author, @Param("observedAt") OffsetDateTime observedAt, @Param("count") int count, @Param("outcome") String outcome, @Param("answers") String answers, @Param("notes") String notes, @Param("snapshot") String snapshot);
    int completeTask(@Param("task") UUID task);
    int completeWork(@Param("work") UUID work);
    List<UUID> findIncidentIds(@Param("farm") UUID farm, @Param("id") UUID id);
    List<Map<String,Object>> findOwnedRecord(@Param("farm") UUID farm, @Param("id") UUID id, @Param("author") UUID author);
    int advanceRecordVersion(@Param("id") UUID id, @Param("version") long version);
    UUID insertCorrection(@Param("farm") UUID farm, @Param("id") UUID id, @Param("author") UUID author, @Param("reason") String reason, @Param("changes") String changes);
    List<Map<String,Object>> findReceipt(@Param("farm") UUID farm, @Param("actor") UUID actor, @Param("id") UUID id);
    Boolean canReadReceipt(@Param("farm") UUID farm, @Param("actor") UUID actor, @Param("pen") UUID pen, @Param("incident") boolean incident);
}
