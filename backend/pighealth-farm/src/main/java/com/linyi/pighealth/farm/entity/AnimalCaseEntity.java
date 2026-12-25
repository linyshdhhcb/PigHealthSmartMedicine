package com.linyi.pighealth.farm.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.OffsetDateTime;
import java.util.UUID;

/** 个体关联病例。仅用于持久层，不直接作为 API 响应。 */
@TableName(value = "animal_case", autoResultMap = true)
public class AnimalCaseEntity {
    /** 主键ID */
    @TableId(value = "id", type = IdType.INPUT)
    private UUID id;

    /** 所属猪场ID */
    @TableField("farm_id")
    private UUID farmId;

    /** 生猪个体ID */
    @TableField("animal_id")
    private UUID animalId;

    /** 个体栏位归属记录ID */
    @TableField("assignment_id")
    private UUID assignmentId;

    /** 病例ID */
    @TableField("case_id")
    private UUID caseId;

    /** 异常记录ID */
    @TableField("incident_id")
    private UUID incidentId;

    /** 关联人账号ID */
    @TableField("linked_by")
    private UUID linkedBy;

    /** 创建时间 */
    @TableField("created_at")
    private OffsetDateTime createdAt;

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }

    public UUID getFarmId() { return farmId; }
    public void setFarmId(UUID farmId) { this.farmId = farmId; }

    public UUID getAnimalId() { return animalId; }
    public void setAnimalId(UUID animalId) { this.animalId = animalId; }

    public UUID getAssignmentId() { return assignmentId; }
    public void setAssignmentId(UUID assignmentId) { this.assignmentId = assignmentId; }

    public UUID getCaseId() { return caseId; }
    public void setCaseId(UUID caseId) { this.caseId = caseId; }

    public UUID getIncidentId() { return incidentId; }
    public void setIncidentId(UUID incidentId) { this.incidentId = incidentId; }

    public UUID getLinkedBy() { return linkedBy; }
    public void setLinkedBy(UUID linkedBy) { this.linkedBy = linkedBy; }

    public OffsetDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(OffsetDateTime createdAt) { this.createdAt = createdAt; }
}
