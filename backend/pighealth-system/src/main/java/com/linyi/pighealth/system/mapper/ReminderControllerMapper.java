package com.linyi.pighealth.system.mapper;

import java.util.*;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface ReminderControllerMapper {
    List<UUID> findSubscriptions(@Param("actor") UUID actor);
    List<Map<String,Object>> findDeliveries(@Param("subscription") UUID subscription);
    List<UUID> subscribe(@Param("actor") UUID actor);
    int stopSubscription(@Param("id") UUID id, @Param("actor") UUID actor);
    List<Map<String,Object>> lockRetryableDelivery(@Param("id") UUID id, @Param("operator") boolean operator, @Param("actor") UUID actor);
    int retryDelivery(@Param("id") UUID id);
}
