package com.linyi.pighealth.system.mapper;

import java.util.*;
import com.linyi.pighealth.system.vo.ReminderViews.Job;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface ReminderWorkerMapper {
    List<Job> claim(@Param("gateway") boolean gateway, @Param("email") boolean email);
    Boolean isCurrent(@Param("id") UUID id, @Param("attempt") int attempt, @Param("recipient") UUID recipient);
    String verifiedRecipient(@Param("id") UUID id, @Param("recipient") UUID recipient);
    int finishAttempt(@Param("state") String state, @Param("error") String error, @Param("delay") int delay, @Param("id") UUID id, @Param("attempt") int attempt);
}
