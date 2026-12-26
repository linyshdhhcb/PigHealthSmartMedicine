package com.linyi.pighealth.ai.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.linyi.pighealth.common.persistence.PostgresTextTypeHandler;
import java.time.OffsetDateTime;
import java.util.UUID;

/** 官网个人会话中已完成的问答轮次。仅用于持久层，不直接作为 API 响应。 */
@TableName(value = "portal_turn", autoResultMap = true)
public class PortalTurnEntity {
    /** 主键标识 */
    @TableId(value = "id", type = IdType.INPUT)
    private UUID id;

    /** 会话所有者账号标识 */
    @TableField("owner_id")
    private UUID ownerId;

    /** 所属官网会话标识 */
    @TableField("conversation_id")
    private UUID conversationId;

    /** 账号内唯一的提问请求标识 */
    @TableField("request_id")
    private UUID requestId;

    /** 会话内轮次序号 */
    @TableField("sequence_no")
    private Integer sequenceNo;

    /** 用户问题 */
    @TableField("question")
    private String question;

    /** 回答、公开引用与证据校验信息 */
    @TableField(value = "answer", typeHandler = PostgresTextTypeHandler.class)
    private String answer;

    /** 创建时间 */
    @TableField("created_at")
    private OffsetDateTime createdAt;

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }

    public UUID getOwnerId() { return ownerId; }
    public void setOwnerId(UUID ownerId) { this.ownerId = ownerId; }

    public UUID getConversationId() { return conversationId; }
    public void setConversationId(UUID conversationId) { this.conversationId = conversationId; }

    public UUID getRequestId() { return requestId; }
    public void setRequestId(UUID requestId) { this.requestId = requestId; }

    public Integer getSequenceNo() { return sequenceNo; }
    public void setSequenceNo(Integer sequenceNo) { this.sequenceNo = sequenceNo; }

    public String getQuestion() { return question; }
    public void setQuestion(String question) { this.question = question; }

    public String getAnswer() { return answer; }
    public void setAnswer(String answer) { this.answer = answer; }

    public OffsetDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(OffsetDateTime createdAt) { this.createdAt = createdAt; }
}
