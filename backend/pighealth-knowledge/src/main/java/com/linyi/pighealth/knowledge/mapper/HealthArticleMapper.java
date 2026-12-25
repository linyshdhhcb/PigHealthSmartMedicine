package com.linyi.pighealth.knowledge.mapper;

import com.linyi.pighealth.knowledge.dto.ArticleRequests.Edit;
import com.linyi.pighealth.knowledge.entity.HealthArticleEntity;
import org.apache.ibatis.annotations.*;
import java.util.List;
import java.util.UUID;

@Mapper
public interface HealthArticleMapper {
    List<HealthArticleEntity> list(@Param("publishedOnly") boolean publishedOnly, @Param("status") String status,
            @Param("query") String query, @Param("category") String category, @Param("limit") int limit, @Param("offset") int offset);
    long count(@Param("publishedOnly") boolean publishedOnly, @Param("status") String status,
            @Param("query") String query, @Param("category") String category);
    HealthArticleEntity find(@Param("id") UUID id, @Param("publishedOnly") boolean publishedOnly);
    HealthArticleEntity lock(@Param("id") UUID id);
    int insert(@Param("id") UUID id, @Param("input") Edit input, @Param("actor") UUID actor);
    int edit(@Param("id") UUID id, @Param("input") Edit input, @Param("actor") UUID actor, @Param("version") long version);
    int transition(@Param("id") UUID id, @Param("status") String status, @Param("actor") UUID actor, @Param("version") long version);
}
