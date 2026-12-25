package com.linyi.pighealth.clinical.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.OffsetDateTime;
import java.util.UUID;

/** 病例异常关联记录。仅用于持久层，不直接作为 API 响应。 复合主键：使用显式 Mapper XML，不使用通用单主键 CRUD。 */
@TableName(value = "case_incident", autoResultMap = true)
public class CaseIncidentEntity {
    /** 所属猪场ID */
    @TableField("farm_id")
    private UUID farmId;

    /** 病例ID */
    @TableField("case_id")
    private UUID caseId;

    /** 异常记录ID */
    @TableField("incident_id")
    private UUID incidentId;

    /** 关联建立时间 */
    @TableField("linked_at")
    private OffsetDateTime linkedAt;

    /** 结束时间 */
    @TableField("ended_at")
    private OffsetDateTime endedAt;

    public UUID getFarmId() { return farmId; }
    public void setFarmId(UUID farmId) { this.farmId = farmId; }

    public UUID getCaseId() { return caseId; }
    public void setCaseId(UUID caseId) { this.caseId = caseId; }

    public UUID getIncidentId() { return incidentId; }
    public void setIncidentId(UUID incidentId) { this.incidentId = incidentId; }

    public OffsetDateTime getLinkedAt() { return linkedAt; }
    public void setLinkedAt(OffsetDateTime linkedAt) { this.linkedAt = linkedAt; }

    public OffsetDateTime getEndedAt() { return endedAt; }
    public void setEndedAt(OffsetDateTime endedAt) { this.endedAt = endedAt; }
}
