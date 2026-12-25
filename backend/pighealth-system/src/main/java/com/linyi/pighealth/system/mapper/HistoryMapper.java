package com.linyi.pighealth.system.mapper;

import com.linyi.pighealth.system.dto.HistoryRequests.Filter;
import java.util.*;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface HistoryMapper {
    List<Map<String,Object>> findHistory(@Param("farm") UUID farm, @Param("filter") Filter filter, @Param("limit") int limit);
    List<Map<String,Object>> summarize(@Param("farm") UUID farm, @Param("filter") Filter filter);
}
