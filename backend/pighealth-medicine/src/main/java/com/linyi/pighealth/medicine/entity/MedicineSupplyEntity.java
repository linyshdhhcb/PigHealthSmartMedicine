package com.linyi.pighealth.medicine.entity;

import com.baomidou.mybatisplus.annotation.*;
import java.time.*;
import java.util.UUID;

@TableName(value = "medicine_supply", autoResultMap = true)
public class MedicineSupplyEntity {
    /** 采购关联流水 */
    @TableId(value = "event_id", type = IdType.INPUT)
    private UUID eventId;
    public UUID getEventId() { return eventId; }
    public void setEventId(UUID value) { this.eventId = value; }

    /** 猪场编号 */
    @TableField("farm_id")
    private UUID farmId;
    public UUID getFarmId() { return farmId; }
    public void setFarmId(UUID value) { this.farmId = value; }

    /** 批号编号 */
    @TableField("lot_id")
    private UUID lotId;
    public UUID getLotId() { return lotId; }
    public void setLotId(UUID value) { this.lotId = value; }

    /** 原始入库流水 */
    @TableField("receipt_id")
    private UUID receiptId;
    public UUID getReceiptId() { return receiptId; }
    public void setReceiptId(UUID value) { this.receiptId = value; }

    /** 供应商 */
    @TableField("supplier")
    private String supplier;
    public String getSupplier() { return supplier; }
    public void setSupplier(String value) { this.supplier = value; }

    /** 采购单号 */
    @TableField("reference")
    private String reference;
    public String getReference() { return reference; }
    public void setReference(String value) { this.reference = value; }

    /** 登记人 */
    @TableField("actor")
    private UUID actor;
    public UUID getActor() { return actor; }
    public void setActor(UUID value) { this.actor = value; }

    /** 登记时间 */
    @TableField("created_at")
    private OffsetDateTime createdAt;
    public OffsetDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(OffsetDateTime value) { this.createdAt = value; }
}
