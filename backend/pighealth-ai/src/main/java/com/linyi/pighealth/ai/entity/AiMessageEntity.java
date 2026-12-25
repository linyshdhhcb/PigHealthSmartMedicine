package com.linyi.pighealth.ai.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.OffsetDateTime;
import java.util.UUID;

/** AI 会话消息。仅用于持久层，不直接作为 API 响应。 */
@TableName(value = "ai_message", autoResultMap = true)
public class AiMessageEntity {
    /** 主键ID */
    @TableId(value = "id", type = IdType.INPUT)
    private UUID id;

    /** 问答会话ID */
    @TableField("conversation_id")
    private UUID conversationId;

    /** 消息顺序号 */
    @TableField("sequence_no")
    private Integer sequenceNo;

    /** 会话消息角色 */
    @TableField("role")
    private String role;

    /** 消息正文 */
    @TableField("body")
    private String body;

    /** 被回复的消息ID */
    @TableField("reply_to")
    private UUID replyTo;

    /** 创建时间 */
    @TableField("created_at")
    private OffsetDateTime createdAt;

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }

    public UUID getConversationId() { return conversationId; }
    public void setConversationId(UUID conversationId) { this.conversationId = conversationId; }

    public Integer getSequenceNo() { return sequenceNo; }
    public void setSequenceNo(Integer sequenceNo) { this.sequenceNo = sequenceNo; }

    public String getRole() { return role; }
    public void setRole(String role) { this.role = role; }

    public String getBody() { return body; }
    public void setBody(String body) { this.body = body; }

    public UUID getReplyTo() { return replyTo; }
    public void setReplyTo(UUID replyTo) { this.replyTo = replyTo; }

    public OffsetDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(OffsetDateTime createdAt) { this.createdAt = createdAt; }
}
