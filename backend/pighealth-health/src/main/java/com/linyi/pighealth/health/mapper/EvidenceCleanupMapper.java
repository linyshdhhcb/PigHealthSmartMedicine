package com.linyi.pighealth.health.mapper;

import java.util.*;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface EvidenceCleanupMapper {
    int retireUnbound(@Param("hours") int hours, @Param("farm") UUID farm);
    List<Map<String,Object>> claimRetired(@Param("farm") UUID farm);
    int markRemoved(@Param("file") UUID file);
}
