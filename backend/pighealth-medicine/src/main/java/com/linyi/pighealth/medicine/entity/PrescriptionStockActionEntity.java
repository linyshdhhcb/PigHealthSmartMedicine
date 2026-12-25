package com.linyi.pighealth.medicine.entity;

import com.baomidou.mybatisplus.annotation.*;
import java.time.OffsetDateTime;
import java.math.BigDecimal;
import java.util.UUID;

@TableName(value = "prescription_stock_action", autoResultMap = true)
public class PrescriptionStockActionEntity {
    @TableId(value="id", type=IdType.INPUT)
    private UUID id;
    @TableField("farm_id")
    private UUID farmId;
    @TableField("prescription_id")
    private UUID prescriptionId;
    @TableField("execution_event_id")
    private UUID executionEventId;
    @TableField("actor")
    private UUID actor;
    @TableField("kind")
    private String kind;
    @TableField("reason")
    private String reason;
    @TableField("created_at")
    private OffsetDateTime createdAt;
    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }
    public UUID getFarmId() { return farmId; }
    public void setFarmId(UUID farmId) { this.farmId = farmId; }
    public UUID getPrescriptionId() { return prescriptionId; }
    public void setPrescriptionId(UUID prescriptionId) { this.prescriptionId = prescriptionId; }
    public UUID getExecutionEventId() { return executionEventId; }
    public void setExecutionEventId(UUID executionEventId) { this.executionEventId = executionEventId; }
    public UUID getActor() { return actor; }
    public void setActor(UUID actor) { this.actor = actor; }
    public String getKind() { return kind; }
    public void setKind(String kind) { this.kind = kind; }
    public String getReason() { return reason; }
    public void setReason(String reason) { this.reason = reason; }
    public OffsetDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(OffsetDateTime createdAt) { this.createdAt = createdAt; }
}
