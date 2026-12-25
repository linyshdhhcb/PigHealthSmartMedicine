package com.linyi.pighealth.ai.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.OffsetDateTime;
import java.util.UUID;

/** AI 问答会话。仅用于持久层，不直接作为 API 响应。 */
@TableName(value = "ai_conversation", autoResultMap = true)
public class AiConversationEntity {
    /** 主键ID */
    @TableId(value = "id", type = IdType.INPUT)
    private UUID id;

    /** 所属猪场ID */
    @TableField("farm_id")
    private UUID farmId;

    /** 会话所有者账号ID */
    @TableField("owner_id")
    private UUID ownerId;

    /** 业务标题 */
    @TableField("title")
    private String title;

    /** 是否仅使用公共知识 */
    @TableField("public_only")
    private Boolean publicOnly;

    /** 创建时间 */
    @TableField("created_at")
    private OffsetDateTime createdAt;

    /** 更新时间 */
    @TableField("updated_at")
    private OffsetDateTime updatedAt;

    /** 关联病例ID */
    @TableField("case_id")
    private UUID caseId;

    /** 统计范围猪舍ID */
    @TableField("house_id")
    private UUID houseId;

    /** 业务统计窗口（天） */
    @TableField("window_days")
    private Integer windowDays;

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }

    public UUID getFarmId() { return farmId; }
    public void setFarmId(UUID farmId) { this.farmId = farmId; }

    public UUID getOwnerId() { return ownerId; }
    public void setOwnerId(UUID ownerId) { this.ownerId = ownerId; }

    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }

    public Boolean getPublicOnly() { return publicOnly; }
    public void setPublicOnly(Boolean publicOnly) { this.publicOnly = publicOnly; }

    public OffsetDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(OffsetDateTime createdAt) { this.createdAt = createdAt; }

    public OffsetDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(OffsetDateTime updatedAt) { this.updatedAt = updatedAt; }

    public UUID getCaseId() { return caseId; }
    public void setCaseId(UUID caseId) { this.caseId = caseId; }

    public UUID getHouseId() { return houseId; }
    public void setHouseId(UUID houseId) { this.houseId = houseId; }

    public Integer getWindowDays() { return windowDays; }
    public void setWindowDays(Integer windowDays) { this.windowDays = windowDays; }
}
