package com.linyi.pighealth.ai.mapper;

import java.util.*;
import java.time.*;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface ModelRegistryMapper {
    List<Map<String,Object>> findProfile(@Param("id") UUID id, @Param("lock") boolean lock);
    List<Map<String,Object>> findProfiles();
    List<Map<String,Object>> findPublicChats();
    List<Map<String,Object>> findAvailableProfiles(@Param("farm") UUID farm);
    List<Map<String,Object>> findCalls(@Param("id") UUID id);
    List<Map<String,Object>> lockCode(@Param("code") String code);
    Boolean purposeUnchanged(@Param("code") String code, @Param("purpose") String purpose);
    UUID insertProfile(@Param("code") String code, @Param("title") String title, @Param("purpose") String purpose, @Param("ref") String ref, @Param("endpoint") String endpoint, @Param("model") String model, @Param("modelRevision") String modelRevision, @Param("scope") String scope, @Param("farm") UUID farm, @Param("dimensions") Integer dimensions, @Param("maxChars") int maxChars, @Param("timeout") int timeout, @Param("actor") UUID actor);
    int markProbe(@Param("ok") boolean ok, @Param("id") UUID id);
    int setEnabled(@Param("enable") boolean enable, @Param("id") UUID id);
    int insertModelCall(@Param("id") UUID id, @Param("farm") UUID farm, @Param("operation") String operation, @Param("outcome") String outcome, @Param("duration") long duration, @Param("size") int size,
            @Param("prompt") Long prompt, @Param("completion") Long completion, @Param("cost") java.math.BigDecimal cost);
}
