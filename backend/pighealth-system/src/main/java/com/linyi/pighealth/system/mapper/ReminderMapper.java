package com.linyi.pighealth.system.mapper;

import java.util.*;
import com.linyi.pighealth.system.vo.ReminderViews.*;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface ReminderMapper {
    List<Subscription> findSubscriptions(@Param("actor") UUID actor);
    List<DeliveryRow> findDeliveries(@Param("subscription") UUID subscription);
    String verifiedEmail(@Param("actor") UUID actor);
    String lockVerifiedEmail(@Param("actor") UUID actor);
    List<UUID> subscribe(@Param("actor") UUID actor, @Param("channel") String channel);
    int stopSubscription(@Param("id") UUID id, @Param("actor") UUID actor);
    List<RetryRow> lockRetryableDelivery(@Param("id") UUID id, @Param("operator") boolean operator, @Param("actor") UUID actor);
    int retryDelivery(@Param("id") UUID id);
}
