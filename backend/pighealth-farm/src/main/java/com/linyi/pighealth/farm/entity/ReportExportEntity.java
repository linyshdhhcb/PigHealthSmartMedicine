package com.linyi.pighealth.farm.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.linyi.pighealth.common.persistence.PostgresTextTypeHandler;
import java.time.OffsetDateTime;
import java.util.UUID;

/** 报表导出任务。仅用于持久层，不直接作为 API 响应。 */
@TableName(value = "report_export", autoResultMap = true)
public class ReportExportEntity {
    /** 主键ID */
    @TableId(value = "id", type = IdType.INPUT)
    private UUID id;

    /** 申请导出报表的账号ID */
    @TableField("actor")
    private UUID actor;

    /** 所属猪场ID */
    @TableField("farm_id")
    private UUID farmId;

    /** 报表导出授权ID */
    @TableField("permission_id")
    private UUID permissionId;

    /** 查询筛选条件 */
    @TableField(value = "filters", typeHandler = PostgresTextTypeHandler.class)
    private String filters;

    /** 报表生成状态 */
    @TableField("state")
    private String state;

    /** 创建时间 */
    @TableField("created_at")
    private OffsetDateTime createdAt;

    /** 有效截止时间 */
    @TableField("expires_at")
    private OffsetDateTime expiresAt;

    /** 报表生成时间 */
    @TableField("generated_at")
    private OffsetDateTime generatedAt;

    /** 清理完成时间 */
    @TableField("cleaned_at")
    private OffsetDateTime cleanedAt;

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }

    public UUID getActor() { return actor; }
    public void setActor(UUID actor) { this.actor = actor; }

    public UUID getFarmId() { return farmId; }
    public void setFarmId(UUID farmId) { this.farmId = farmId; }

    public UUID getPermissionId() { return permissionId; }
    public void setPermissionId(UUID permissionId) { this.permissionId = permissionId; }

    public String getFilters() { return filters; }
    public void setFilters(String filters) { this.filters = filters; }

    public String getState() { return state; }
    public void setState(String state) { this.state = state; }

    public OffsetDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(OffsetDateTime createdAt) { this.createdAt = createdAt; }

    public OffsetDateTime getExpiresAt() { return expiresAt; }
    public void setExpiresAt(OffsetDateTime expiresAt) { this.expiresAt = expiresAt; }

    public OffsetDateTime getGeneratedAt() { return generatedAt; }
    public void setGeneratedAt(OffsetDateTime generatedAt) { this.generatedAt = generatedAt; }

    public OffsetDateTime getCleanedAt() { return cleanedAt; }
    public void setCleanedAt(OffsetDateTime cleanedAt) { this.cleanedAt = cleanedAt; }
}
