package com.linyi.pighealth.clinical.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.linyi.pighealth.common.persistence.PostgresTextTypeHandler;
import java.time.OffsetDateTime;
import java.util.UUID;

/** 病例处置方案。仅用于持久层，不直接作为 API 响应。 */
@TableName(value = "care_plan", autoResultMap = true)
public class CarePlanEntity {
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

    /** 业务修订版本号 */
    @TableField("revision")
    private Integer revision;

    /** 异常记录ID */
    @TableField("incident_id")
    private UUID incidentId;

    /** 批次栏位存栏版本 */
    @TableField("location_version")
    private Long locationVersion;

    /** 专业确认记录ID */
    @TableField("confirmation_id")
    private UUID confirmationId;

    /** 处置方案正文 */
    @TableField("content")
    private String content;

    /** 是否要求执行反馈 */
    @TableField("feedback_required")
    private String feedbackRequired;

    /** 执行人账号ID */
    @TableField("worker_id")
    private UUID workerId;

    /** 办理截止时间 */
    @TableField("due_at")
    private OffsetDateTime dueAt;

    /** 复查截止时间 */
    @TableField("follow_up_due_at")
    private OffsetDateTime followUpDueAt;

    /** 处置方案执行状态 */
    @TableField("status")
    private String status;

    /** 变更原因 */
    @TableField("change_reason")
    private String changeReason;

    /** 方案签发人账号ID */
    @TableField("signed_by")
    private UUID signedBy;

    /** 方案签发时间 */
    @TableField("signed_at")
    private OffsetDateTime signedAt;

    /** 乐观锁数据版本 */
    @TableField("row_version")
    private Long rowVersion;

    /** 创建时间 */
    @TableField("created_at")
    private OffsetDateTime createdAt;

    /** 目标执行猪栏ID */
    @TableField("target_pen_id")
    private UUID targetPenId;

    /** 签发时目标存栏快照 */
    @TableField(value = "target_snapshot", typeHandler = PostgresTextTypeHandler.class)
    private String targetSnapshot;

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }

    public UUID getFarmId() { return farmId; }
    public void setFarmId(UUID farmId) { this.farmId = farmId; }

    public UUID getCaseId() { return caseId; }
    public void setCaseId(UUID caseId) { this.caseId = caseId; }

    public UUID getRoundId() { return roundId; }
    public void setRoundId(UUID roundId) { this.roundId = roundId; }

    public Integer getRevision() { return revision; }
    public void setRevision(Integer revision) { this.revision = revision; }

    public UUID getIncidentId() { return incidentId; }
    public void setIncidentId(UUID incidentId) { this.incidentId = incidentId; }

    public Long getLocationVersion() { return locationVersion; }
    public void setLocationVersion(Long locationVersion) { this.locationVersion = locationVersion; }

    public UUID getConfirmationId() { return confirmationId; }
    public void setConfirmationId(UUID confirmationId) { this.confirmationId = confirmationId; }

    public String getContent() { return content; }
    public void setContent(String content) { this.content = content; }

    public String getFeedbackRequired() { return feedbackRequired; }
    public void setFeedbackRequired(String feedbackRequired) { this.feedbackRequired = feedbackRequired; }

    public UUID getWorkerId() { return workerId; }
    public void setWorkerId(UUID workerId) { this.workerId = workerId; }

    public OffsetDateTime getDueAt() { return dueAt; }
    public void setDueAt(OffsetDateTime dueAt) { this.dueAt = dueAt; }

    public OffsetDateTime getFollowUpDueAt() { return followUpDueAt; }
    public void setFollowUpDueAt(OffsetDateTime followUpDueAt) { this.followUpDueAt = followUpDueAt; }

    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }

    public String getChangeReason() { return changeReason; }
    public void setChangeReason(String changeReason) { this.changeReason = changeReason; }

    public UUID getSignedBy() { return signedBy; }
    public void setSignedBy(UUID signedBy) { this.signedBy = signedBy; }

    public OffsetDateTime getSignedAt() { return signedAt; }
    public void setSignedAt(OffsetDateTime signedAt) { this.signedAt = signedAt; }

    public Long getRowVersion() { return rowVersion; }
    public void setRowVersion(Long rowVersion) { this.rowVersion = rowVersion; }

    public OffsetDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(OffsetDateTime createdAt) { this.createdAt = createdAt; }

    public UUID getTargetPenId() { return targetPenId; }
    public void setTargetPenId(UUID targetPenId) { this.targetPenId = targetPenId; }

    public String getTargetSnapshot() { return targetSnapshot; }
    public void setTargetSnapshot(String targetSnapshot) { this.targetSnapshot = targetSnapshot; }
}
