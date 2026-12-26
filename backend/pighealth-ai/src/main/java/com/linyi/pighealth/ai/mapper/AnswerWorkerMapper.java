package com.linyi.pighealth.ai.mapper;

import java.util.*;
import java.time.*;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface AnswerWorkerMapper {
    int failTimedOutRuns();
    List<Map<String,Object>> claimRun();
    int generating(@Param("run") UUID run);
    int markFailed(@Param("error") String error, @Param("run") UUID run);
    Boolean isRunning(@Param("run") UUID run);
    List<String> findVisibleHistory(@Param("conversation") UUID conversation, @Param("session") UUID session, @Param("actor") UUID actor, @Param("farm") UUID farm, @Param("context") long context);
    List<UUID> lockRunning(@Param("run") UUID run);
    int insertCitation(@Param("message") UUID message, @Param("key") String key, @Param("revision") UUID revision, @Param("build") UUID build, @Param("chunk") UUID chunk, @Param("retrieval") String retrieval);
    int updateMessage(@Param("body") String body, @Param("message") UUID message);
    int completeRun(@Param("status") String status, @Param("error") String error, @Param("warnings") String warnings, @Param("run") UUID run);
}
