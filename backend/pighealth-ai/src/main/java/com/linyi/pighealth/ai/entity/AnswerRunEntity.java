package com.linyi.pighealth.ai.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.linyi.pighealth.common.persistence.PostgresTextTypeHandler;
import java.time.OffsetDateTime;
import java.util.UUID;

/** AI 回答执行记录。仅用于持久层，不直接作为 API 响应。 */
@TableName(value = "answer_run", autoResultMap = true)
public class AnswerRunEntity {
    /** 会话所有者对完整回答的评价类别 */
    @TableField("feedback")
    private String feedback;

    public String getFeedback() { return feedback; }
    public void setFeedback(String feedback) { this.feedback = feedback; }

    /** 主键ID */
    @TableId(value = "id", type = IdType.INPUT)
    private UUID id;

    /** 问答会话ID */
    @TableField("conversation_id")
    private UUID conversationId;

    /** AI 消息ID */
    @TableField("message_id")
    private UUID messageId;

    /** 设备会话ID */
    @TableField("session_id")
    private UUID sessionId;

    /** 当前空间上下文版本 */
    @TableField("context_epoch")
    private Long contextEpoch;

    /** 请求追踪ID */
    @TableField("trace_id")
    private UUID traceId;

    /** 提示词版本 */
    @TableField("prompt_version")
    private String promptVersion;

    /** 对话模型配置版本ID */
    @TableField("chat_id")
    private UUID chatId;

    /** 向量模型配置版本ID */
    @TableField("embedding_id")
    private UUID embeddingId;

    /** 重排模型配置版本ID */
    @TableField("rerank_id")
    private UUID rerankId;

    /** 回答生成状态 */
    @TableField("status")
    private String status;

    /** 回答执行警告 */
    @TableField(value = "warnings", typeHandler = PostgresTextTypeHandler.class)
    private String warnings;

    /** 失败错误码 */
    @TableField("error_code")
    private String errorCode;

    /** 创建时间 */
    @TableField("created_at")
    private OffsetDateTime createdAt;

    /** 开始时间 */
    @TableField("started_at")
    private OffsetDateTime startedAt;

    /** 执行完成时间 */
    @TableField("finished_at")
    private OffsetDateTime finishedAt;

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }

    public UUID getConversationId() { return conversationId; }
    public void setConversationId(UUID conversationId) { this.conversationId = conversationId; }

    public UUID getMessageId() { return messageId; }
    public void setMessageId(UUID messageId) { this.messageId = messageId; }

    public UUID getSessionId() { return sessionId; }
    public void setSessionId(UUID sessionId) { this.sessionId = sessionId; }

    public Long getContextEpoch() { return contextEpoch; }
    public void setContextEpoch(Long contextEpoch) { this.contextEpoch = contextEpoch; }

    public UUID getTraceId() { return traceId; }
    public void setTraceId(UUID traceId) { this.traceId = traceId; }

    public String getPromptVersion() { return promptVersion; }
    public void setPromptVersion(String promptVersion) { this.promptVersion = promptVersion; }

    public UUID getChatId() { return chatId; }
    public void setChatId(UUID chatId) { this.chatId = chatId; }

    public UUID getEmbeddingId() { return embeddingId; }
    public void setEmbeddingId(UUID embeddingId) { this.embeddingId = embeddingId; }

    public UUID getRerankId() { return rerankId; }
    public void setRerankId(UUID rerankId) { this.rerankId = rerankId; }

    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }

    public String getWarnings() { return warnings; }
    public void setWarnings(String warnings) { this.warnings = warnings; }

    public String getErrorCode() { return errorCode; }
    public void setErrorCode(String errorCode) { this.errorCode = errorCode; }

    public OffsetDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(OffsetDateTime createdAt) { this.createdAt = createdAt; }

    public OffsetDateTime getStartedAt() { return startedAt; }
    public void setStartedAt(OffsetDateTime startedAt) { this.startedAt = startedAt; }

    public OffsetDateTime getFinishedAt() { return finishedAt; }
    public void setFinishedAt(OffsetDateTime finishedAt) { this.finishedAt = finishedAt; }
}
