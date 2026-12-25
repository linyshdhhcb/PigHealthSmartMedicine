package com.linyi.pighealth.ai.mapper;

import java.util.*;
import java.time.*;
import java.math.BigDecimal;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface RetrievalExperimentsMapper {
    List<Map<String,Object>> findExperiments(@Param("farm") UUID farm);
    List<Map<String,Object>> findLabels(@Param("farm") UUID farm);
    List<String> findReport(@Param("id") UUID id, @Param("farm") UUID farm);
    List<Map<String,Object>> findSamples(@Param("id") UUID id);
    List<UUID> insertSample(@Param("id") UUID id, @Param("question") int question, @Param("method") String method, @Param("rank") int rank, @Param("chunk") UUID chunk, @Param("supported") boolean supported, @Param("actor") UUID actor);
    Integer countActiveBuilds(@Param("farm") UUID farm, @Param("builds") UUID[] builds);
    UUID findExperimentProfile(@Param("id") UUID id, @Param("farm") UUID farm);
    List<Map<String,Object>> findChunks(@Param("farm") UUID farm, @Param("profile") UUID profile);
    List<UUID> findNearest(@Param("builds") UUID[] builds, @Param("vector") String vector);
    Map<String,Object> findProfile(@Param("id") UUID id);
    Map<String,Object> findReranker(@Param("id") UUID id);
    UUID insertExperiment(@Param("farm") UUID farm, @Param("actor") UUID actor, @Param("profile") UUID profile, @Param("builds") UUID[] builds, @Param("payload") String payload);
}
