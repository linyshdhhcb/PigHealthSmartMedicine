package com.linyi.pighealth.farm.mapper;

import java.util.*;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface StockReviewsMapper {
    List<Map<String,Object>> findReviews(@Param("farm") UUID farm);
    List<Map<String,Object>> findMovement(@Param("farm") UUID farm, @Param("event") UUID event);
    UUID insertReview(@Param("farm") UUID farm, @Param("event") UUID event, @Param("actor") UUID actor, @Param("previous") int previous, @Param("proposed") int proposed, @Param("reason") String reason);
    int insertReviewWork(@Param("farm") UUID farm, @Param("id") UUID id);
    List<Map<String,Object>> lockReview(@Param("farm") UUID farm, @Param("id") UUID id);
    int resolveReview(@Param("status") String status, @Param("actor") UUID actor, @Param("reason") String reason, @Param("snapshot") String snapshot, @Param("id") UUID id, @Param("farm") UUID farm);
    int closeReviewWork(@Param("reason") String reason, @Param("farm") UUID farm, @Param("id") UUID id);
}
