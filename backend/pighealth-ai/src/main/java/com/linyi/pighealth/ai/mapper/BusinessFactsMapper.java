package com.linyi.pighealth.ai.mapper;

import java.util.*;
import java.time.*;
import java.math.BigDecimal;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface BusinessFactsMapper {
    List<Map<String,Object>> findHouses(@Param("farm") UUID farm, @Param("manager") boolean manager, @Param("actor") UUID actor);
    List<Map<String,Object>> findLiveFacts(@Param("message") UUID message, @Param("live") boolean live);
    List<UUID> findEvidence(@Param("message") UUID message);
    List<Map<String,Object>> findCitation(@Param("message") UUID message, @Param("farm") UUID farm, @Param("user") UUID user);
    int capture(@Param("conversation") UUID conversation, @Param("message") UUID message, @Param("clinical") boolean clinical);
}
