package com.linyi.pighealth.clinical.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.OffsetDateTime;
import java.util.UUID;

/** 防疫任务派发记录。仅用于持久层，不直接作为 API 响应。 */
@TableName(value = "prevention_assignment", autoResultMap = true)
public class PreventionAssignmentEntity {
    /** 主键ID */
    @TableId(value = "id", type = IdType.INPUT)
    private UUID id;

    /** 所属猪场ID */
    @TableField("farm_id")
    private UUID farmId;

    /** 防疫目标ID */
    @TableField("target_id")
    private UUID targetId;

    /** 业务修订版本号 */
    @TableField("revision")
    private Integer revision;

    /** 指派时间 */
    @TableField("assigned_at")
    private OffsetDateTime assignedAt;

    /** 派发人账号ID */
    @TableField("dispatcher")
    private UUID dispatcher;

    /** 执行人账号ID */
    @TableField("assignee_id")
    private UUID assigneeId;

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }

    public UUID getFarmId() { return farmId; }
    public void setFarmId(UUID farmId) { this.farmId = farmId; }

    public UUID getTargetId() { return targetId; }
    public void setTargetId(UUID targetId) { this.targetId = targetId; }

    public Integer getRevision() { return revision; }
    public void setRevision(Integer revision) { this.revision = revision; }

    public OffsetDateTime getAssignedAt() { return assignedAt; }
    public void setAssignedAt(OffsetDateTime assignedAt) { this.assignedAt = assignedAt; }

    public UUID getDispatcher() { return dispatcher; }
    public void setDispatcher(UUID dispatcher) { this.dispatcher = dispatcher; }

    public UUID getAssigneeId() { return assigneeId; }
    public void setAssigneeId(UUID assigneeId) { this.assigneeId = assigneeId; }
}
