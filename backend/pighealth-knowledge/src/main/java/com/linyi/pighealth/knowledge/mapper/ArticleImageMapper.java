package com.linyi.pighealth.knowledge.mapper;

import org.apache.ibatis.annotations.*;
import com.linyi.pighealth.knowledge.entity.HealthArticleImageEntity;
import java.util.UUID;

@Mapper
public interface ArticleImageMapper {
    record Image(UUID id, UUID uploadedBy, String mediaType, String digest, int byteSize, int width, int height) {}
    HealthArticleImageEntity find(@Param("id") UUID id);
    int insert(Image image);
}
