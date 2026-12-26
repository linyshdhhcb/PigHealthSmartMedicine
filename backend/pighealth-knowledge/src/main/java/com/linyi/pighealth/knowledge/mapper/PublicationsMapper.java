package com.linyi.pighealth.knowledge.mapper;

import java.util.*;
import java.time.*;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface PublicationsMapper {
    List<Map<String,Object>> findHistory(@Param("source") UUID source, @Param("farm") UUID farm);
    List<Map<String,Object>> findReviewSnapshot(@Param("farm") UUID farm, @Param("revision") UUID revision);
    List<Map<String,Object>> lockSource(@Param("source") UUID source);
    List<Map<String,Object>> lockRevision(@Param("revision") UUID revision);
    List<Map<String,Object>> findReviewedSnapshot(@Param("farm") UUID farm, @Param("revision") UUID revision);
    List<Map<String,Object>> findVerifiedChunks(@Param("revision") UUID revision);
    Integer countManifestChunks(@Param("revision") UUID revision);
    UUID insertBuild(@Param("source") UUID source, @Param("revision") UUID revision, @Param("review") UUID review, @Param("profile") String profile, @Param("count") int count, @Param("actor") UUID actor, @Param("embeddingProfile") UUID embeddingProfile);
    List<Map<String,Object>> findProbeMatches(@Param("query") String query, @Param("vector") String vector, @Param("build") UUID build, @Param("revision") UUID revision);
    List<com.linyi.pighealth.knowledge.service.ProbeRanking.Passage> findComparisonCorpus(
            @Param("farm") UUID farm, @Param("revision") UUID revision,
            @Param("build") UUID build, @Param("vector") String vector);
    int insertProbe(@Param("build") UUID build, @Param("actor") UUID actor, @Param("query") String query, @Param("expected") int expected, @Param("matches") String matches, @Param("comparison") String comparison, @Param("passed") boolean passed);
    int setBuildStatus(@Param("status") String status, @Param("id") UUID id);
    List<Map<String,Object>> findProbeResult(@Param("build") UUID build);
    int setDimensions(@Param("dimensions") int dimensions, @Param("id") UUID id);
    int insertEmbedding(@Param("id") UUID id, @Param("revision") UUID revision, @Param("chunk") UUID chunk, @Param("vector") String vector);
    List<Map<String,Object>> findLiveMatches(@Param("farm") UUID farm, @Param("manager") boolean manager, @Param("actor") UUID actor, @Param("query") String query);
    List<Map<String,Object>> lockSourceEpoch(@Param("source") UUID source, @Param("farm") UUID farm);
    List<Map<String,Object>> lockRevisionStatus(@Param("revision") UUID revision, @Param("source") UUID source);
    List<UUID> findActiveBuild(@Param("source") UUID source);
    int removeActivePublication(@Param("source") UUID source);
    int withdrawRevision(@Param("source") UUID source, @Param("revision") UUID revision, @Param("wholeSource") boolean wholeSource);
    List<Map<String,Object>> findPublishReview(@Param("farm") UUID farm, @Param("revision") UUID revision);
    List<Map<String,Object>> findPassedBuild(@Param("source") UUID source, @Param("revision") UUID revision, @Param("review") UUID review, @Param("build") UUID build);
    Boolean isHistorical(@Param("revision") UUID revision);
    int archivePublished(@Param("source") UUID source);
    int markPublished(@Param("revision") UUID revision);
    int upsertPublication(@Param("source") UUID source, @Param("revision") UUID revision, @Param("next") UUID next, @Param("actor") UUID actor);
    int incrementVisibility(@Param("source") UUID source);
    UUID insertPublicationEvent(@Param("source") UUID source, @Param("revision") UUID revision, @Param("old") UUID old, @Param("next") UUID next, @Param("event") String event, @Param("actor") UUID actor, @Param("reason") String reason);
}
