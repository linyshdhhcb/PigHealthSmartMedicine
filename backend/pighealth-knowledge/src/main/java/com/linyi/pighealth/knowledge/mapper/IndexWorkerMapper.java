package com.linyi.pighealth.knowledge.mapper;

import java.util.*;
import java.time.*;
import java.math.BigDecimal;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface IndexWorkerMapper {
    List<Map<String,Object>> findLostJobs();
    List<Map<String,Object>> claimJob();
    int updateStage(@Param("stage") String stage, @Param("id") UUID id, @Param("lease") UUID lease);
    int failJob(@Param("code") String code, @Param("id") UUID id, @Param("lease") UUID lease);
    int finishRevision(@Param("status") String status, @Param("job") UUID job);
    int insertAudit(@Param("action") String action, @Param("job") UUID job);
    int requeueBusy(@Param("id") UUID id, @Param("lease") UUID lease);
    int insertArtifact(@Param("revision") UUID revision, @Param("job") UUID job, @Param("markdown") String markdown, @Param("manifest") String manifest, @Param("report") String report, @Param("digest") String digest);
    int succeedJob(@Param("id") UUID id);
    record ChunkRow(int ordinal, String upstreamId, String kind, String headingPath,
            String body, String embeddingInput, String inputDigest, String sourceRanges, int tokens) {}
    int insertChunks(@Param("revision") UUID revision, @Param("chunks") List<ChunkRow> chunks);
}
