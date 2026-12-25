package com.linyi.pighealth.health.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.OffsetDateTime;
import java.util.UUID;

/** 巡检记录更正。仅用于持久层，不直接作为 API 响应。 */
@TableName(value = "inspection_correction", autoResultMap = true)
public class InspectionCorrectionEntity {
    /** 主键ID */
    @TableId(value = "id", type = IdType.INPUT)
    private UUID id;

    /** 所属猪场ID */
    @TableField("farm_id")
    private UUID farmId;

    /** 原巡检记录ID */
    @TableField("record_id")
    private UUID recordId;

    /** 作者账号ID */
    @TableField("author")
    private UUID author;

    /** 创建时间 */
    @TableField("created_at")
    private OffsetDateTime createdAt;

    /** 业务操作原因 */
    @TableField("reason")
    private String reason;

    /** 巡检记录更正项 */
    @TableField("changes")
    private String changes;

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }

    public UUID getFarmId() { return farmId; }
    public void setFarmId(UUID farmId) { this.farmId = farmId; }

    public UUID getRecordId() { return recordId; }
    public void setRecordId(UUID recordId) { this.recordId = recordId; }

    public UUID getAuthor() { return author; }
    public void setAuthor(UUID author) { this.author = author; }

    public OffsetDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(OffsetDateTime createdAt) { this.createdAt = createdAt; }

    public String getReason() { return reason; }
    public void setReason(String reason) { this.reason = reason; }

    public String getChanges() { return changes; }
    public void setChanges(String changes) { this.changes = changes; }
}
