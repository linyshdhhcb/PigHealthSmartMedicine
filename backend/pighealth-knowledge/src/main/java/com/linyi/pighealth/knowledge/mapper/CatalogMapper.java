package com.linyi.pighealth.knowledge.mapper;

import com.linyi.pighealth.knowledge.vo.CatalogReviewerVO;

import com.linyi.pighealth.knowledge.entity.CatalogRevisionEntity;

import java.util.*;
import java.time.*;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface CatalogMapper {
    List<Map<String,Object>> findPlatformCatalog();
    List<Map<String,Object>> findPublishedCatalog(@Param("kind") String kind);
    List<Map<String,Object>> findPublishedDetail(@Param("kind") String kind, @Param("id") UUID id);
    List<CatalogReviewerVO> findReviewers(@Param("actor") UUID actor);
    List<Map<String,Object>> findEvidence(@Param("term") String term);
    List<Map<String,Object>> findTasks(@Param("user") UUID user);
    List<Map<String,Object>> findReviewerGrant(@Param("reviewer") UUID reviewer);
    UUID insertEntry(@Param("kind") String kind, @Param("code") String code);
    List<Map<String,Object>> lockEntry(@Param("owner") UUID owner, @Param("kind") String kind, @Param("code") String code);
    List<Map<String,Object>> findLatestRevision(@Param("owner") UUID owner);
    int cancelReviewWork(@Param("owner") UUID owner);
    int archivePreviousReview(@Param("owner") UUID owner);
    UUID upsertCategory(@Param("kind") String kind, @Param("name") String name);
    UUID insertCatalogRevision(@Param("kind") String kind, @Param("owner") UUID owner, @Param("revision") int revision, @Param("category") UUID category, @Param("title") String title, @Param("aliases") String aliases, @Param("summary") String summary, @Param("cautions") String cautions, @Param("admin") UUID admin, @Param("reviewer") UUID reviewer, @Param("grant") UUID grant, @Param("expiry") OffsetDateTime expiry);
    int insertEvidence(@Param("id") UUID id, @Param("build") UUID build, @Param("chunk") UUID chunk);
    int insertReviewWork(@Param("id") UUID id, @Param("reviewer") UUID reviewer, @Param("expiry") OffsetDateTime expiry);
    List<Map<String,Object>> lockRevisionEntry(@Param("id") UUID id);
    List<CatalogRevisionEntity> lockRevision(@Param("id") UUID id);
    List<Map<String,Object>> findAuthorizedReview(@Param("id") UUID id, @Param("actor") UUID actor);
    int recordReview(@Param("status") String status, @Param("reason") String reason, @Param("id") UUID id);
    int completeReviewWork(@Param("id") UUID id);
    List<UUID> lockEvidenceSources(@Param("id") UUID id);
    List<Map<String,Object>> findCatalogValidity(@Param("id") UUID id);
    int archivePreviousPublished(@Param("entry") UUID entry);
    int publishCatalog(@Param("reason") String reason, @Param("id") UUID id);
    int withdrawCatalog(@Param("reason") String reason, @Param("id") UUID id);
}
