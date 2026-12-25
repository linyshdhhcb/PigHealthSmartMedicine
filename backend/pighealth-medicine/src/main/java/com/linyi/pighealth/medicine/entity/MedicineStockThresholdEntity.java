package com.linyi.pighealth.medicine.entity;

import com.baomidou.mybatisplus.annotation.*;
import java.time.OffsetDateTime;
import java.math.BigDecimal;
import java.util.UUID;

@TableName(value = "medicine_stock_threshold", autoResultMap = true)
public class MedicineStockThresholdEntity {
    @TableId(value="id", type=IdType.INPUT)
    private UUID id;
    @TableField("farm_id")
    private UUID farmId;
    @TableField("medicine_entry_id")
    private UUID medicineEntryId;
    @TableField("unit")
    private String unit;
    @TableField("minimum_balance")
    private BigDecimal minimumBalance;
    @TableField("row_version")
    private Long rowVersion;
    @TableField("updated_by")
    private UUID updatedBy;
    @TableField("updated_at")
    private OffsetDateTime updatedAt;
    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }
    public UUID getFarmId() { return farmId; }
    public void setFarmId(UUID farmId) { this.farmId = farmId; }
    public UUID getMedicineEntryId() { return medicineEntryId; }
    public void setMedicineEntryId(UUID medicineEntryId) { this.medicineEntryId = medicineEntryId; }
    public String getUnit() { return unit; }
    public void setUnit(String unit) { this.unit = unit; }
    public BigDecimal getMinimumBalance() { return minimumBalance; }
    public void setMinimumBalance(BigDecimal minimumBalance) { this.minimumBalance = minimumBalance; }
    public Long getRowVersion() { return rowVersion; }
    public void setRowVersion(Long rowVersion) { this.rowVersion = rowVersion; }
    public UUID getUpdatedBy() { return updatedBy; }
    public void setUpdatedBy(UUID updatedBy) { this.updatedBy = updatedBy; }
    public OffsetDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(OffsetDateTime updatedAt) { this.updatedAt = updatedAt; }
}
