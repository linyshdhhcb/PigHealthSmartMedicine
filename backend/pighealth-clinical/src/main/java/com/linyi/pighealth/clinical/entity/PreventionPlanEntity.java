package com.linyi.pighealth.clinical.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.OffsetDateTime;
import java.util.UUID;

/** 防疫计划。仅用于持久层，不直接作为 API 响应。 */
@TableName(value = "prevention_plan", autoResultMap = true)
public class PreventionPlanEntity {
    /** 主键ID */
    @TableId(value = "id", type = IdType.INPUT)
    private UUID id;

    /** 所属猪场ID */
    @TableField("farm_id")
    private UUID farmId;

    /** 猪群批次ID */
    @TableField("batch_id")
    private UUID batchId;

    /** 防疫计划编码 */
    @TableField("code")
    private String code;

    /** 业务标题 */
    @TableField("title")
    private String title;

    /** 是否要求复查 */
    @TableField("review_required")
    private String reviewRequired;

    /** 责任兽医账号ID */
    @TableField("owner_vet_id")
    private UUID ownerVetId;

    /** 是否涉及用药 */
    @TableField("medicated")
    private Boolean medicated;

    /** 业务状态 */
    @TableField("status")
    private String status;

    /** 创建时间 */
    @TableField("created_at")
    private OffsetDateTime createdAt;

    /** 乐观锁数据版本 */
    @TableField("row_version")
    private Long rowVersion;

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }

    public UUID getFarmId() { return farmId; }
    public void setFarmId(UUID farmId) { this.farmId = farmId; }

    public UUID getBatchId() { return batchId; }
    public void setBatchId(UUID batchId) { this.batchId = batchId; }

    public String getCode() { return code; }
    public void setCode(String code) { this.code = code; }

    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }

    public String getReviewRequired() { return reviewRequired; }
    public void setReviewRequired(String reviewRequired) { this.reviewRequired = reviewRequired; }

    public UUID getOwnerVetId() { return ownerVetId; }
    public void setOwnerVetId(UUID ownerVetId) { this.ownerVetId = ownerVetId; }

    public Boolean getMedicated() { return medicated; }
    public void setMedicated(Boolean medicated) { this.medicated = medicated; }

    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }

    public OffsetDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(OffsetDateTime createdAt) { this.createdAt = createdAt; }

    public Long getRowVersion() { return rowVersion; }
    public void setRowVersion(Long rowVersion) { this.rowVersion = rowVersion; }
}
