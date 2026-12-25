package com.linyi.pighealth.knowledge.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.OffsetDateTime;
import java.util.UUID;

/** 知识发布与撤回记录。仅用于持久层，不直接作为 API 响应。 */
@TableName(value = "publication_event", autoResultMap = true)
public class PublicationEventEntity {
    /** 主键ID */
    @TableId(value = "id", type = IdType.INPUT)
    private UUID id;

    /** 知识来源ID */
    @TableField("source_id")
    private UUID sourceId;

    /** 发布或撤回的文档版本ID */
    @TableField("revision_id")
    private UUID revisionId;

    /** 原索引构建ID */
    @TableField("old_build_id")
    private UUID oldBuildId;

    /** 新发布索引构建ID */
    @TableField("new_build_id")
    private UUID newBuildId;

    /** 操作类型 */
    @TableField("action")
    private String action;

    /** 操作者账号ID */
    @TableField("actor_id")
    private UUID actorId;

    /** 业务操作原因 */
    @TableField("reason")
    private String reason;

    /** 创建时间 */
    @TableField("created_at")
    private OffsetDateTime createdAt;

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }

    public UUID getSourceId() { return sourceId; }
    public void setSourceId(UUID sourceId) { this.sourceId = sourceId; }

    public UUID getRevisionId() { return revisionId; }
    public void setRevisionId(UUID revisionId) { this.revisionId = revisionId; }

    public UUID getOldBuildId() { return oldBuildId; }
    public void setOldBuildId(UUID oldBuildId) { this.oldBuildId = oldBuildId; }

    public UUID getNewBuildId() { return newBuildId; }
    public void setNewBuildId(UUID newBuildId) { this.newBuildId = newBuildId; }

    public String getAction() { return action; }
    public void setAction(String action) { this.action = action; }

    public UUID getActorId() { return actorId; }
    public void setActorId(UUID actorId) { this.actorId = actorId; }

    public String getReason() { return reason; }
    public void setReason(String reason) { this.reason = reason; }

    public OffsetDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(OffsetDateTime createdAt) { this.createdAt = createdAt; }
}
