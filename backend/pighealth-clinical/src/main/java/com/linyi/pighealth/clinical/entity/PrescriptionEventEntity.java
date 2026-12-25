package com.linyi.pighealth.clinical.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.OffsetDateTime;
import java.util.UUID;

/** 处方执行与状态事件。仅用于持久层，不直接作为 API 响应。 */
@TableName(value = "prescription_event", autoResultMap = true)
public class PrescriptionEventEntity {
    /** 主键ID */
    @TableId(value = "id", type = IdType.INPUT)
    private UUID id;

    /** 所属猪场ID */
    @TableField("farm_id")
    private UUID farmId;

    /** 关联处方ID */
    @TableField("prescription_id")
    private UUID prescriptionId;

    /** 操作者账号ID */
    @TableField("actor")
    private UUID actor;

    /** 操作类型 */
    @TableField("action")
    private String action;

    /** 处方实际执行事实 */
    @TableField("evidence")
    private String evidence;

    /** 实际事件发生时间 */
    @TableField("occurred_at")
    private OffsetDateTime occurredAt;

    /** 创建时间 */
    @TableField("created_at")
    private OffsetDateTime createdAt;

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }

    public UUID getFarmId() { return farmId; }
    public void setFarmId(UUID farmId) { this.farmId = farmId; }

    public UUID getPrescriptionId() { return prescriptionId; }
    public void setPrescriptionId(UUID prescriptionId) { this.prescriptionId = prescriptionId; }

    public UUID getActor() { return actor; }
    public void setActor(UUID actor) { this.actor = actor; }

    public String getAction() { return action; }
    public void setAction(String action) { this.action = action; }

    public String getEvidence() { return evidence; }
    public void setEvidence(String evidence) { this.evidence = evidence; }

    public OffsetDateTime getOccurredAt() { return occurredAt; }
    public void setOccurredAt(OffsetDateTime occurredAt) { this.occurredAt = occurredAt; }

    public OffsetDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(OffsetDateTime createdAt) { this.createdAt = createdAt; }
}
