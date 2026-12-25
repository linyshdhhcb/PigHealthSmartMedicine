package com.linyi.pighealth.system.mapper;

import java.util.*;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface ReminderWorkerMapper {
    List<Map<String,Object>> claim();
    Boolean isCurrent(@Param("id") UUID id, @Param("attempt") int attempt, @Param("recipient") UUID recipient);
    int finishAttempt(@Param("state") String state, @Param("error") String error, @Param("delay") int delay, @Param("id") UUID id, @Param("attempt") int attempt);
}
