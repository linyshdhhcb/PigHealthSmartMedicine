package com.linyi.pighealth.ai.mapper;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/** Ownership is mandatory even when a conversation or request identifier is already known. */
@Mapper
public interface PortalHistoryMapper {
    record Conversation(UUID id, String title, long version, Instant updatedAt, int turnCount) {
        @Override public String toString() { return "Conversation[redacted]"; }
    }

    record StoredTurn(UUID id, UUID conversationId, int sequence, String question, String answerJson, Instant createdAt) {
        @Override public String toString() { return "StoredTurn[redacted]"; }
    }

    List<Conversation> list(@Param("owner") UUID owner, @Param("offset") int offset);

    Optional<Conversation> find(@Param("owner") UUID owner, @Param("id") UUID id, @Param("lock") boolean lock);

    List<StoredTurn> turns(@Param("owner") UUID owner, @Param("id") UUID id,
                           @Param("before") Integer before, @Param("limit") int limit);

    Optional<StoredTurn> byRequest(@Param("owner") UUID owner, @Param("requestId") UUID requestId);

    UUID create(@Param("owner") UUID owner, @Param("title") String title);

    int rename(@Param("owner") UUID owner, @Param("id") UUID id,
               @Param("version") long version, @Param("title") String title);

    int remove(@Param("owner") UUID owner, @Param("id") UUID id, @Param("version") long version);

    int append(@Param("owner") UUID owner, @Param("id") UUID id, @Param("version") long version,
               @Param("requestId") UUID requestId, @Param("question") String question,
               @Param("answerJson") String answerJson);
}
