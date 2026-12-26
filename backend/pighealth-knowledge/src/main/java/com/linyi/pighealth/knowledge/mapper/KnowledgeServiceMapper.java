package com.linyi.pighealth.knowledge.mapper;

import java.util.*;
import java.time.*;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface KnowledgeServiceMapper {
    int insertFile(@Param("id") UUID id, @Param("farm") UUID farm, @Param("actor") UUID actor, @Param("digest") String digest, @Param("size") int size, @Param("extension") String extension);
    List<Map<String,Object>> findFile(@Param("farm") UUID farm, @Param("id") UUID id);
    List<Map<String,Object>> findBases(@Param("farm") UUID farm);
    UUID insertBase(@Param("farm") UUID farm, @Param("code") String code, @Param("title") String title, @Param("audience") String audience, @Param("actor") UUID actor);
    List<Map<String,Object>> findBase(@Param("base") UUID base, @Param("farm") UUID farm);
    int classify(@Param("farm") UUID farm, @Param("id") UUID id, @Param("version") long version,
            @Param("topic") String topic, @Param("until") java.time.LocalDate until);
    List<Map<String,Object>> findRevisions(@Param("farm") UUID farm, @Param("base") UUID base);
    List<Map<String,Object>> findReceipt(@Param("farm") UUID farm, @Param("job") UUID job);
    List<Map<String,Object>> lockBase(@Param("base") UUID base, @Param("farm") UUID farm);
    List<Map<String,Object>> findOwnedFile(@Param("file") UUID file, @Param("farm") UUID farm, @Param("actor") UUID actor);
    UUID upsertSource(@Param("farm") UUID farm, @Param("base") UUID base, @Param("sourceKey") String sourceKey);
    List<UUID> findExistingJob(@Param("source") UUID source, @Param("digest") String digest, @Param("profile") String profile);
    UUID insertRevision(@Param("farm") UUID farm, @Param("source") UUID source, @Param("title") String title, @Param("file") UUID file, @Param("digest") String digest, @Param("profile") String profile, @Param("actor") UUID actor);
    UUID insertJob(@Param("farm") UUID farm, @Param("revision") UUID revision);
    List<Map<String,Object>> lockCapacity();
    Boolean hasCapacity();
    List<Map<String,Object>> findJob(@Param("farm") UUID farm, @Param("id") UUID id);
    List<Map<String,Object>> findJobHistory(@Param("revision") UUID revision);
    List<Map<String,Object>> findArtifact(@Param("id") UUID id);
    List<Map<String,Object>> findChunks(@Param("revision") UUID revision);
    List<Map<String,Object>> lockJob(@Param("farm") UUID farm, @Param("id") UUID id);
    int markProcessing(@Param("revision") UUID revision);
    UUID retryJob(@Param("farm") UUID farm, @Param("revision") UUID revision, @Param("attempt") int attempt);
}
