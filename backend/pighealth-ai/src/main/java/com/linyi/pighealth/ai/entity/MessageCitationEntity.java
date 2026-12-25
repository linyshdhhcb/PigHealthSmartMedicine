package com.linyi.pighealth.ai.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import java.util.UUID;

/** AI 消息知识引用。仅用于持久层，不直接作为 API 响应。 复合主键：使用显式 Mapper XML，不使用通用单主键 CRUD。 */
@TableName(value = "message_citation", autoResultMap = true)
public class MessageCitationEntity {
    /** AI 消息ID */
    @TableField("message_id")
    private UUID messageId;

    /** 回答内引用标识 */
    @TableField("key")
    private String key;

    /** 被引用知识文档版本ID */
    @TableField("revision_id")
    private UUID revisionId;

    /** 索引构建ID */
    @TableField("build_id")
    private UUID buildId;

    /** 知识分块ID */
    @TableField("chunk_id")
    private UUID chunkId;

    /** 命中分块检索详情 */
    @TableField("retrieval")
    private String retrieval;

    public UUID getMessageId() { return messageId; }
    public void setMessageId(UUID messageId) { this.messageId = messageId; }

    public String getKey() { return key; }
    public void setKey(String key) { this.key = key; }

    public UUID getRevisionId() { return revisionId; }
    public void setRevisionId(UUID revisionId) { this.revisionId = revisionId; }

    public UUID getBuildId() { return buildId; }
    public void setBuildId(UUID buildId) { this.buildId = buildId; }

    public UUID getChunkId() { return chunkId; }
    public void setChunkId(UUID chunkId) { this.chunkId = chunkId; }

    public String getRetrieval() { return retrieval; }
    public void setRetrieval(String retrieval) { this.retrieval = retrieval; }
}
