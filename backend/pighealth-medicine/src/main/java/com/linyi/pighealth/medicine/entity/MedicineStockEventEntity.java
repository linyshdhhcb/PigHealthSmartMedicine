package com.linyi.pighealth.medicine.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

/** 药品库存流水。仅用于持久层，不直接作为 API 响应。 */
@TableName(value = "medicine_stock_event", autoResultMap = true)
public class MedicineStockEventEntity {
    /** 主键ID */
    @TableId(value = "id", type = IdType.INPUT)
    private UUID id;

    /** 所属猪场ID */
    @TableField("farm_id")
    private UUID farmId;

    /** 药品库存批号ID */
    @TableField("lot_id")
    private UUID lotId;

    /** 操作者账号ID */
    @TableField("actor")
    private UUID actor;

    /** 业务类型 */
    @TableField("kind")
    private String kind;

    /** 库存变动数量 */
    @TableField("delta")
    private BigDecimal delta;

    /** 变动后库存余额 */
    @TableField("balance")
    private BigDecimal balance;

    /** 批号流水版本号 */
    @TableField("version")
    private Long version;

    /** 业务操作原因 */
    @TableField("reason")
    private String reason;

    /** 被冲销的原流水ID */
    @TableField("reversed_event_id")
    private UUID reversedEventId;

    /** 操作发生时间 */
    @TableField("happened_at")
    private OffsetDateTime happenedAt;

    @TableField("source_type")
    private String sourceType;
    @TableField("prescription_id")
    private UUID prescriptionId;
    @TableField("source_id")
    private UUID sourceId;

    public String getSourceType() { return sourceType; }
    public void setSourceType(String sourceType) { this.sourceType = sourceType; }
    public UUID getPrescriptionId() { return prescriptionId; }
    public void setPrescriptionId(UUID prescriptionId) { this.prescriptionId = prescriptionId; }
    public UUID getSourceId() { return sourceId; }
    public void setSourceId(UUID sourceId) { this.sourceId = sourceId; }

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }

    public UUID getFarmId() { return farmId; }
    public void setFarmId(UUID farmId) { this.farmId = farmId; }

    public UUID getLotId() { return lotId; }
    public void setLotId(UUID lotId) { this.lotId = lotId; }

    public UUID getActor() { return actor; }
    public void setActor(UUID actor) { this.actor = actor; }

    public String getKind() { return kind; }
    public void setKind(String kind) { this.kind = kind; }

    public BigDecimal getDelta() { return delta; }
    public void setDelta(BigDecimal delta) { this.delta = delta; }

    public BigDecimal getBalance() { return balance; }
    public void setBalance(BigDecimal balance) { this.balance = balance; }

    public Long getVersion() { return version; }
    public void setVersion(Long version) { this.version = version; }

    public String getReason() { return reason; }
    public void setReason(String reason) { this.reason = reason; }

    public UUID getReversedEventId() { return reversedEventId; }
    public void setReversedEventId(UUID reversedEventId) { this.reversedEventId = reversedEventId; }

    public OffsetDateTime getHappenedAt() { return happenedAt; }
    public void setHappenedAt(OffsetDateTime happenedAt) { this.happenedAt = happenedAt; }
}
