package com.linyi.pighealth.clinical.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.OffsetDateTime;
import java.util.UUID;

/** 处置任务执行记录。仅用于持久层，不直接作为 API 响应。 */
@TableName(value = "execution_record", autoResultMap = true)
public class ExecutionRecordEntity {
    /** 主键ID */
    @TableId(value = "id", type = IdType.INPUT)
    private UUID id;

    /** 所属猪场ID */
    @TableField("farm_id")
    private UUID farmId;

    /** 任务ID */
    @TableField("task_id")
    private UUID taskId;

    /** 任务执行人账号ID */
    @TableField("actor_id")
    private UUID actorId;

    /** 执行记录动作类型 */
    @TableField("action")
    private String action;

    /** 实际事件发生时间 */
    @TableField("occurred_at")
    private OffsetDateTime occurredAt;

    /** 创建时间 */
    @TableField("created_at")
    private OffsetDateTime createdAt;

    /** 执行结果内容 */
    @TableField("result")
    private String result;

    /** 本次完成项目 */
    @TableField("completed_items")
    private String completedItems;

    /** 实际执行对象快照 */
    @TableField("actual_target")
    private String actualTarget;

    /** 执行结果核实状态 */
    @TableField("verification_status")
    private String verificationStatus;

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }

    public UUID getFarmId() { return farmId; }
    public void setFarmId(UUID farmId) { this.farmId = farmId; }

    public UUID getTaskId() { return taskId; }
    public void setTaskId(UUID taskId) { this.taskId = taskId; }

    public UUID getActorId() { return actorId; }
    public void setActorId(UUID actorId) { this.actorId = actorId; }

    public String getAction() { return action; }
    public void setAction(String action) { this.action = action; }

    public OffsetDateTime getOccurredAt() { return occurredAt; }
    public void setOccurredAt(OffsetDateTime occurredAt) { this.occurredAt = occurredAt; }

    public OffsetDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(OffsetDateTime createdAt) { this.createdAt = createdAt; }

    public String getResult() { return result; }
    public void setResult(String result) { this.result = result; }

    public String getCompletedItems() { return completedItems; }
    public void setCompletedItems(String completedItems) { this.completedItems = completedItems; }

    public String getActualTarget() { return actualTarget; }
    public void setActualTarget(String actualTarget) { this.actualTarget = actualTarget; }

    public String getVerificationStatus() { return verificationStatus; }
    public void setVerificationStatus(String verificationStatus) { this.verificationStatus = verificationStatus; }
}
