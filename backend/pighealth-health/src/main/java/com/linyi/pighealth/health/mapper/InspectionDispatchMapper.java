package com.linyi.pighealth.health.mapper;

import java.util.*;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface InspectionDispatchMapper {
    List<UUID> lockDueFarms();
    List<UUID> lockDuePlans(@Param("farm") UUID farm);
    int issueTaskAndWorkItem(@Param("id") UUID id);
    int advancePlan(@Param("id") UUID id);
}
