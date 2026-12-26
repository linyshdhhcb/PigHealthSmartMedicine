package com.linyi.pighealth.farm.mapper;

import com.linyi.pighealth.farm.dto.SensorRequests.*;
import com.linyi.pighealth.farm.vo.SensorView;
import org.apache.ibatis.annotations.*;
import java.util.*;

@Mapper
public interface SensorMapper {
    List<SensorView> list(@Param("farm") UUID farm);
    UUID register(@Param("farm") UUID farm, @Param("input") Register input);
    String metric(@Param("farm") UUID farm, @Param("id") UUID id);
    UUID recordSample(@Param("farm") UUID farm, @Param("id") UUID id,
            @Param("actor") UUID actor, @Param("input") Import input);
}
