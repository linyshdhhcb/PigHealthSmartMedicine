package com.linyi.pighealth.ai.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.OffsetDateTime;
import java.util.UUID;

/** 官网个人问答会话。仅用于持久层，不直接作为 API 响应。 */
@TableName(value = "portal_conversation", autoResultMap = true)
public class PortalConversationEntity {
    /** 主键标识 */
    @TableId(value = "id", type = IdType.INPUT)
    private UUID id;

    /** 会话所有者账号标识 */
    @TableField("owner_id")
    private UUID ownerId;

    /** 会话标题 */
    @TableField("title")
    private String title;

    /** 会话并发控制版本 */
    @TableField("row_version")
    private Long rowVersion;

    /** 已完成问答轮数 */
    @TableField("turn_count")
    private Integer turnCount;

    /** 创建时间 */
    @TableField("created_at")
    private OffsetDateTime createdAt;

    /** 最近更新时间 */
    @TableField("updated_at")
    private OffsetDateTime updatedAt;

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }

    public UUID getOwnerId() { return ownerId; }
    public void setOwnerId(UUID ownerId) { this.ownerId = ownerId; }

    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }

    public Long getRowVersion() { return rowVersion; }
    public void setRowVersion(Long rowVersion) { this.rowVersion = rowVersion; }

    public Integer getTurnCount() { return turnCount; }
    public void setTurnCount(Integer turnCount) { this.turnCount = turnCount; }

    public OffsetDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(OffsetDateTime createdAt) { this.createdAt = createdAt; }

    public OffsetDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(OffsetDateTime updatedAt) { this.updatedAt = updatedAt; }
}
