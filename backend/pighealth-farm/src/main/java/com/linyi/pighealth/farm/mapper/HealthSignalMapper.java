package com.linyi.pighealth.farm.mapper;

import com.linyi.pighealth.farm.dto.HealthSignalRequests.Rule;
import com.linyi.pighealth.farm.vo.HealthSignalBoard.*;
import org.apache.ibatis.annotations.*;
import java.util.*;

@Mapper
public interface HealthSignalMapper {
    Settings settings(@Param("farm") UUID farm);
    List<Entry> entries(@Param("farm") UUID farm, @Param("actor") UUID actor, @Param("manager") boolean manager);
    int transfer(@Param("farm") UUID farm, @Param("id") UUID id,
            @Param("version") long version, @Param("number") String number);
    int configure(@Param("farm") UUID farm, @Param("rule") Rule rule);
    int scan(@Param("farm") UUID farm);
    int resolve(@Param("farm") UUID farm, @Param("id") UUID id,
            @Param("version") long version, @Param("resolution") String resolution,
            @Param("actor") UUID actor, @Param("manager") boolean manager);
}
