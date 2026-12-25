package com.linyi.pighealth.ai.mapper;

import java.util.*;
import java.time.*;
import java.math.BigDecimal;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface KnowledgeSearchMapper {
    List<Map<String,Object>> findCandidates(@Param("session") UUID session, @Param("account") UUID account, @Param("farm") UUID farm, @Param("context") long context, @Param("publicOnly") boolean publicOnly);
    Boolean hasReader(@Param("session") UUID session, @Param("account") UUID account, @Param("farm") UUID farm, @Param("context") long context);
    Integer countVisibleBuilds(@Param("session") UUID session, @Param("account") UUID account, @Param("farm") UUID farm, @Param("context") long context, @Param("publicOnly") boolean publicOnly, @Param("ids") UUID[] ids);
    List<UUID> findNearest(@Param("session") UUID session, @Param("account") UUID account, @Param("farm") UUID farm, @Param("context") long context, @Param("publicOnly") boolean publicOnly, @Param("model") UUID model, @Param("dimension") int dimension, @Param("vector") String vector);
}
