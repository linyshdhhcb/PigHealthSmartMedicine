package com.linyi.pighealth.ai.mapper;

import com.linyi.pighealth.ai.entity.AiConversationEntity;

import java.util.*;
import java.time.*;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface ConversationsMapper {
    UUID insertConversation(@Param("farm") UUID farm, @Param("owner") UUID owner, @Param("title") String title, @Param("publicOnly") boolean publicOnly, @Param("caseId") UUID caseId, @Param("house") UUID house, @Param("days") Integer days);
    List<Map<String,Object>> findAllowedConversation(@Param("id") UUID id);
    List<Map<String,Object>> findConversations(@Param("farm") UUID farm, @Param("owner") UUID owner);
    List<AiConversationEntity> lockConversation(@Param("id") UUID id, @Param("owner") UUID owner, @Param("farm") UUID farm);
    List<UUID> findActiveRuns(@Param("conversation") UUID conversation);
    Integer nextSequence(@Param("conversation") UUID conversation);
    UUID insertQuestion(@Param("conversation") UUID conversation, @Param("sequence") int sequence, @Param("question") String question);
    UUID insertAnswer(@Param("conversation") UUID conversation, @Param("sequence") int sequence, @Param("question") UUID question);
    int touchConversation(@Param("conversation") UUID conversation);
    UUID insertRun(@Param("conversation") UUID conversation, @Param("message") UUID message, @Param("session") UUID session, @Param("context") long context, @Param("trace") UUID trace, @Param("chat") UUID chat, @Param("embed") UUID embed, @Param("rank") UUID rank);
    List<Map<String,Object>> findRunReceipt(@Param("id") UUID id);
    List<Map<String,Object>> findOwnedConversation(@Param("id") UUID id, @Param("owner") UUID owner, @Param("farm") UUID farm);
    List<Map<String,Object>> findMessages(@Param("session") UUID session, @Param("owner") UUID owner, @Param("farm") UUID farm, @Param("context") long context, @Param("id") UUID id,
            @Param("beforeSequence") Integer beforeSequence, @Param("limit") Integer limit);
    List<Map<String,Object>> findStream(@Param("id") UUID id, @Param("owner") UUID owner, @Param("farm") UUID farm);
    List<Map<String,Object>> findSnapshot(@Param("session") UUID session, @Param("owner") UUID owner, @Param("farm") UUID farm, @Param("context") long context, @Param("run") UUID run);
    List<Map<String,Object>> findOwnedRun(@Param("id") UUID id, @Param("owner") UUID owner, @Param("farm") UUID farm);
    int cancelRun(@Param("id") UUID id);
    int updateFeedback(@Param("id") UUID id, @Param("owner") UUID owner, @Param("farm") UUID farm,
            @Param("category") String category, @Param("previous") String previous);
    List<Map<String,Object>> findCitation(@Param("message") UUID message, @Param("session") UUID session, @Param("owner") UUID owner, @Param("farm") UUID farm, @Param("context") long context, @Param("key") String key);
}
