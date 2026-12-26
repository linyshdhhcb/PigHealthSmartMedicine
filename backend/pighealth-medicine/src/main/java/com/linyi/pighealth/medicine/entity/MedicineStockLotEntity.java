package com.linyi.pighealth.medicine.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;

/** 药品批号库存台账。仅用于持久层，不直接作为 API 响应。 */
@TableName(value = "medicine_stock_lot", autoResultMap = true)
public class MedicineStockLotEntity {
    /** 批号召回原因 */
    @TableField("recall_reason")
    private String recallReason;
    public String getRecallReason() { return recallReason; }
    public void setRecallReason(String value) { recallReason = value; }
    /** 主键ID */
    @TableId(value = "id", type = IdType.INPUT)
    private UUID id;

    /** 所属猪场ID */
    @TableField("farm_id")
    private UUID farmId;

    /** 兽药目录条目ID */
    @TableField("medicine_entry_id")
    private UUID medicineEntryId;

    /** 兽药目录版本ID */
    @TableField("medicine_revision_id")
    private UUID medicineRevisionId;

    /** 实际药品包装批号 */
    @TableField("lot_no")
    private String lotNo;

    /** 库存计量单位 */
    @TableField("unit")
    private String unit;

    /** 药品有效期日期 */
    @TableField("expires_on")
    private LocalDate expiresOn;

    /** 当前实物库存余额 */
    @TableField("balance")
    private BigDecimal balance;

    /** 乐观锁数据版本 */
    @TableField("row_version")
    private Long rowVersion;

    /** 创建时间 */
    @TableField("created_at")
    private OffsetDateTime createdAt;

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }

    public UUID getFarmId() { return farmId; }
    public void setFarmId(UUID farmId) { this.farmId = farmId; }

    public UUID getMedicineEntryId() { return medicineEntryId; }
    public void setMedicineEntryId(UUID medicineEntryId) { this.medicineEntryId = medicineEntryId; }

    public UUID getMedicineRevisionId() { return medicineRevisionId; }
    public void setMedicineRevisionId(UUID medicineRevisionId) { this.medicineRevisionId = medicineRevisionId; }

    public String getLotNo() { return lotNo; }
    public void setLotNo(String lotNo) { this.lotNo = lotNo; }

    public String getUnit() { return unit; }
    public void setUnit(String unit) { this.unit = unit; }

    public LocalDate getExpiresOn() { return expiresOn; }
    public void setExpiresOn(LocalDate expiresOn) { this.expiresOn = expiresOn; }

    public BigDecimal getBalance() { return balance; }
    public void setBalance(BigDecimal balance) { this.balance = balance; }

    public Long getRowVersion() { return rowVersion; }
    public void setRowVersion(Long rowVersion) { this.rowVersion = rowVersion; }

    public OffsetDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(OffsetDateTime createdAt) { this.createdAt = createdAt; }
}
