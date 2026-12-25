package com.linyi.pighealth.clinical.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.linyi.pighealth.common.persistence.PostgresTextTypeHandler;
import java.time.OffsetDateTime;
import java.util.UUID;

/** 兽医处方。仅用于持久层，不直接作为 API 响应。 */
@TableName(value = "prescription", autoResultMap = true)
public class PrescriptionEntity {
    /** 主键ID */
    @TableId(value = "id", type = IdType.INPUT)
    private UUID id;

    /** 所属猪场ID */
    @TableField("farm_id")
    private UUID farmId;

    /** 病例ID */
    @TableField("case_id")
    private UUID caseId;

    /** 诊疗轮次ID */
    @TableField("round_id")
    private UUID roundId;

    /** 异常记录ID */
    @TableField("incident_id")
    private UUID incidentId;

    /** 专业确认记录ID */
    @TableField("confirmation_id")
    private UUID confirmationId;

    /** 批次栏位存栏版本 */
    @TableField("location_version")
    private Long locationVersion;

    /** 业务修订版本号 */
    @TableField("revision")
    private Integer revision;

    /** 作者账号ID */
    @TableField("author_id")
    private UUID authorId;

    /** 复核人账号ID */
    @TableField("reviewer_id")
    private UUID reviewerId;

    /** 执行人账号ID */
    @TableField("worker_id")
    private UUID workerId;

    /** 处方专业依据 */
    @TableField("basis")
    private String basis;

    /** 处方执行限制 */
    @TableField("restrictions")
    private String restrictions;

    /** 处方有效截止时间 */
    @TableField("valid_until")
    private OffsetDateTime validUntil;

    /** 创建时间 */
    @TableField("created_at")
    private OffsetDateTime createdAt;

    /** 处方复核与执行状态 */
    @TableField("status")
    private String status;

    /** 乐观锁数据版本 */
    @TableField("row_version")
    private Long rowVersion;

    /** 业务操作原因 */
    @TableField("reason")
    private String reason;

    /** 目标执行猪栏ID */
    @TableField("target_pen_id")
    private UUID targetPenId;

    /** 处方签发目标快照 */
    @TableField(value = "target_snapshot", typeHandler = PostgresTextTypeHandler.class)
    private String targetSnapshot;

    @TableField("inventory_required")
    private Boolean inventoryRequired;

    public Boolean getInventoryRequired() { return inventoryRequired; }
    public void setInventoryRequired(Boolean inventoryRequired) { this.inventoryRequired = inventoryRequired; }

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }

    public UUID getFarmId() { return farmId; }
    public void setFarmId(UUID farmId) { this.farmId = farmId; }

    public UUID getCaseId() { return caseId; }
    public void setCaseId(UUID caseId) { this.caseId = caseId; }

    public UUID getRoundId() { return roundId; }
    public void setRoundId(UUID roundId) { this.roundId = roundId; }

    public UUID getIncidentId() { return incidentId; }
    public void setIncidentId(UUID incidentId) { this.incidentId = incidentId; }

    public UUID getConfirmationId() { return confirmationId; }
    public void setConfirmationId(UUID confirmationId) { this.confirmationId = confirmationId; }

    public Long getLocationVersion() { return locationVersion; }
    public void setLocationVersion(Long locationVersion) { this.locationVersion = locationVersion; }

    public Integer getRevision() { return revision; }
    public void setRevision(Integer revision) { this.revision = revision; }

    public UUID getAuthorId() { return authorId; }
    public void setAuthorId(UUID authorId) { this.authorId = authorId; }

    public UUID getReviewerId() { return reviewerId; }
    public void setReviewerId(UUID reviewerId) { this.reviewerId = reviewerId; }

    public UUID getWorkerId() { return workerId; }
    public void setWorkerId(UUID workerId) { this.workerId = workerId; }

    public String getBasis() { return basis; }
    public void setBasis(String basis) { this.basis = basis; }

    public String getRestrictions() { return restrictions; }
    public void setRestrictions(String restrictions) { this.restrictions = restrictions; }

    public OffsetDateTime getValidUntil() { return validUntil; }
    public void setValidUntil(OffsetDateTime validUntil) { this.validUntil = validUntil; }

    public OffsetDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(OffsetDateTime createdAt) { this.createdAt = createdAt; }

    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }

    public Long getRowVersion() { return rowVersion; }
    public void setRowVersion(Long rowVersion) { this.rowVersion = rowVersion; }

    public String getReason() { return reason; }
    public void setReason(String reason) { this.reason = reason; }

    public UUID getTargetPenId() { return targetPenId; }
    public void setTargetPenId(UUID targetPenId) { this.targetPenId = targetPenId; }

    public String getTargetSnapshot() { return targetSnapshot; }
    public void setTargetSnapshot(String targetSnapshot) { this.targetSnapshot = targetSnapshot; }
}
