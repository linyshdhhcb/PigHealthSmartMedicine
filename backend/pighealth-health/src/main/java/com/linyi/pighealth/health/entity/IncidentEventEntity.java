package com.linyi.pighealth.health.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.OffsetDateTime;
import java.util.UUID;

/** 异常处理事件。仅用于持久层，不直接作为 API 响应。 */
@TableName(value = "incident_event", autoResultMap = true)
public class IncidentEventEntity {
    /** 主键ID */
    @TableId(value = "id", type = IdType.INPUT)
    private Long id;

    /** 所属猪场ID */
    @TableField("farm_id")
    private UUID farmId;

    /** 异常记录ID */
    @TableField("incident_id")
    private UUID incidentId;

    /** 操作者账号ID */
    @TableField("actor_id")
    private UUID actorId;

    /** 操作类型 */
    @TableField("action")
    private String action;

    /** 记录说明 */
    @TableField("note")
    private String note;

    /** 操作发生时间 */
    @TableField("happened_at")
    private OffsetDateTime happenedAt;

    /** 异常处理反馈 */
    @TableField("feedback")
    private String feedback;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public UUID getFarmId() { return farmId; }
    public void setFarmId(UUID farmId) { this.farmId = farmId; }

    public UUID getIncidentId() { return incidentId; }
    public void setIncidentId(UUID incidentId) { this.incidentId = incidentId; }

    public UUID getActorId() { return actorId; }
    public void setActorId(UUID actorId) { this.actorId = actorId; }

    public String getAction() { return action; }
    public void setAction(String action) { this.action = action; }

    public String getNote() { return note; }
    public void setNote(String note) { this.note = note; }

    public OffsetDateTime getHappenedAt() { return happenedAt; }
    public void setHappenedAt(OffsetDateTime happenedAt) { this.happenedAt = happenedAt; }

    public String getFeedback() { return feedback; }
    public void setFeedback(String feedback) { this.feedback = feedback; }
}
