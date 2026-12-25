package com.linyi.pighealth.system.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.OffsetDateTime;
import java.util.UUID;

/** 操作审计日志。仅用于持久层，不直接作为 API 响应。 */
@TableName(value = "audit_event", autoResultMap = true)
public class AuditEventEntity {
    /** 主键ID */
    @TableId(value = "id", type = IdType.INPUT)
    private UUID id;

    /** 操作者账号ID */
    @TableField("actor")
    private UUID actor;

    /** 所属猪场ID */
    @TableField("farm_id")
    private UUID farmId;

    /** 操作类型 */
    @TableField("action")
    private String action;

    /** 被操作对象ID */
    @TableField("subject")
    private UUID subject;

    /** 业务操作原因 */
    @TableField("reason")
    private String reason;

    /** 请求追踪ID */
    @TableField("request_id")
    private UUID requestId;

    /** 操作发生时间 */
    @TableField("happened_at")
    private OffsetDateTime happenedAt;

    /** 操作结果（成功、拒绝或失败） */
    @TableField("outcome")
    private String outcome;

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }

    public UUID getActor() { return actor; }
    public void setActor(UUID actor) { this.actor = actor; }

    public UUID getFarmId() { return farmId; }
    public void setFarmId(UUID farmId) { this.farmId = farmId; }

    public String getAction() { return action; }
    public void setAction(String action) { this.action = action; }

    public UUID getSubject() { return subject; }
    public void setSubject(UUID subject) { this.subject = subject; }

    public String getReason() { return reason; }
    public void setReason(String reason) { this.reason = reason; }

    public UUID getRequestId() { return requestId; }
    public void setRequestId(UUID requestId) { this.requestId = requestId; }

    public OffsetDateTime getHappenedAt() { return happenedAt; }
    public void setHappenedAt(OffsetDateTime happenedAt) { this.happenedAt = happenedAt; }

    public String getOutcome() { return outcome; }
    public void setOutcome(String outcome) { this.outcome = outcome; }
}
