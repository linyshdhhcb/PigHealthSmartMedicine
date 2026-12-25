package com.linyi.pighealth.clinical.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.OffsetDateTime;
import java.util.UUID;

/** 防疫计划执行目标。仅用于持久层，不直接作为 API 响应。 */
@TableName(value = "prevention_target", autoResultMap = true)
public class PreventionTargetEntity {
    /** 主键ID */
    @TableId(value = "id", type = IdType.INPUT)
    private UUID id;

    /** 所属猪场ID */
    @TableField("farm_id")
    private UUID farmId;

    /** 计划ID */
    @TableField("plan_id")
    private UUID planId;

    /** 所在猪栏ID */
    @TableField("pen_id")
    private UUID penId;

    /** 批次栏位存栏版本 */
    @TableField("location_version")
    private Long locationVersion;

    /** 业务修订版本号 */
    @TableField("revision")
    private Integer revision;

    /** 乐观锁数据版本 */
    @TableField("row_version")
    private Long rowVersion;

    /** 计划目标头数 */
    @TableField("target_count")
    private Integer targetCount;

    /** 累计防疫完成头数 */
    @TableField("completed")
    private Integer completed;

    /** 业务时段开始时间 */
    @TableField("window_start")
    private OffsetDateTime windowStart;

    /** 业务时段结束时间 */
    @TableField("window_end")
    private OffsetDateTime windowEnd;

    /** 执行人账号ID */
    @TableField("assignee_id")
    private UUID assigneeId;

    /** 关联处方ID */
    @TableField("prescription_id")
    private UUID prescriptionId;

    /** 防疫目标执行状态 */
    @TableField("status")
    private String status;

    /** 业务操作原因 */
    @TableField("reason")
    private String reason;

    /** 复核说明 */
    @TableField("review_note")
    private String reviewNote;

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }

    public UUID getFarmId() { return farmId; }
    public void setFarmId(UUID farmId) { this.farmId = farmId; }

    public UUID getPlanId() { return planId; }
    public void setPlanId(UUID planId) { this.planId = planId; }

    public UUID getPenId() { return penId; }
    public void setPenId(UUID penId) { this.penId = penId; }

    public Long getLocationVersion() { return locationVersion; }
    public void setLocationVersion(Long locationVersion) { this.locationVersion = locationVersion; }

    public Integer getRevision() { return revision; }
    public void setRevision(Integer revision) { this.revision = revision; }

    public Long getRowVersion() { return rowVersion; }
    public void setRowVersion(Long rowVersion) { this.rowVersion = rowVersion; }

    public Integer getTargetCount() { return targetCount; }
    public void setTargetCount(Integer targetCount) { this.targetCount = targetCount; }

    public Integer getCompleted() { return completed; }
    public void setCompleted(Integer completed) { this.completed = completed; }

    public OffsetDateTime getWindowStart() { return windowStart; }
    public void setWindowStart(OffsetDateTime windowStart) { this.windowStart = windowStart; }

    public OffsetDateTime getWindowEnd() { return windowEnd; }
    public void setWindowEnd(OffsetDateTime windowEnd) { this.windowEnd = windowEnd; }

    public UUID getAssigneeId() { return assigneeId; }
    public void setAssigneeId(UUID assigneeId) { this.assigneeId = assigneeId; }

    public UUID getPrescriptionId() { return prescriptionId; }
    public void setPrescriptionId(UUID prescriptionId) { this.prescriptionId = prescriptionId; }

    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }

    public String getReason() { return reason; }
    public void setReason(String reason) { this.reason = reason; }

    public String getReviewNote() { return reviewNote; }
    public void setReviewNote(String reviewNote) { this.reviewNote = reviewNote; }
}
