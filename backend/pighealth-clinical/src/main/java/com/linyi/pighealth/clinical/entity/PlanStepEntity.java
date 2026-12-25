package com.linyi.pighealth.clinical.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.OffsetDateTime;
import java.util.UUID;

/** 处置方案步骤。仅用于持久层，不直接作为 API 响应。 复合主键：使用显式 Mapper XML，不使用通用单主键 CRUD。 */
@TableName(value = "plan_step", autoResultMap = true)
public class PlanStepEntity {
    /** 所属猪场ID */
    @TableField("farm_id")
    private UUID farmId;

    /** 处置方案ID */
    @TableField("plan_id")
    private UUID planId;

    /** 方案步骤序号 */
    @TableField("ordinal")
    private Integer ordinal;

    /** 业务正文内容 */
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

    public UUID getFarmId() { return farmId; }
    public void setFarmId(UUID farmId) { this.farmId = farmId; }

    public UUID getPlanId() { return planId; }
    public void setPlanId(UUID planId) { this.planId = planId; }

    public Integer getOrdinal() { return ordinal; }
    public void setOrdinal(Integer ordinal) { this.ordinal = ordinal; }

    public String getContent() { return content; }
    public void setContent(String content) { this.content = content; }

    public String getFeedbackRequired() { return feedbackRequired; }
    public void setFeedbackRequired(String feedbackRequired) { this.feedbackRequired = feedbackRequired; }

    public UUID getWorkerId() { return workerId; }
    public void setWorkerId(UUID workerId) { this.workerId = workerId; }

    public OffsetDateTime getDueAt() { return dueAt; }
    public void setDueAt(OffsetDateTime dueAt) { this.dueAt = dueAt; }
}
