package com.linyi.pighealth.health.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.OffsetDateTime;
import java.util.UUID;

/** 异常补充材料。仅用于持久层，不直接作为 API 响应。 */
@TableName(value = "incident_supplement", autoResultMap = true)
public class IncidentSupplementEntity {
    /** 主键ID */
    @TableId(value = "id", type = IdType.INPUT)
    private UUID id;

    /** 所属猪场ID */
    @TableField("farm_id")
    private UUID farmId;

    /** 异常记录ID */
    @TableField("incident_id")
    private UUID incidentId;

    /** 作者账号ID */
    @TableField("author")
    private UUID author;

    /** 创建时间 */
    @TableField("created_at")
    private OffsetDateTime createdAt;

    /** 业务描述 */
    @TableField("description")
    private String description;

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }

    public UUID getFarmId() { return farmId; }
    public void setFarmId(UUID farmId) { this.farmId = farmId; }

    public UUID getIncidentId() { return incidentId; }
    public void setIncidentId(UUID incidentId) { this.incidentId = incidentId; }

    public UUID getAuthor() { return author; }
    public void setAuthor(UUID author) { this.author = author; }

    public OffsetDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(OffsetDateTime createdAt) { this.createdAt = createdAt; }

    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
}
