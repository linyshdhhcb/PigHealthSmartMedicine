package com.linyi.pighealth.farm.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.OffsetDateTime;
import java.util.UUID;

/** 个体批次栏位流转记录。仅用于持久层，不直接作为 API 响应。 */
@TableName(value = "animal_assignment", autoResultMap = true)
public class AnimalAssignmentEntity {
    /** 主键ID */
    @TableId(value = "id", type = IdType.INPUT)
    private UUID id;

    /** 所属猪场ID */
    @TableField("farm_id")
    private UUID farmId;

    /** 生猪个体ID */
    @TableField("animal_id")
    private UUID animalId;

    /** 猪群批次ID */
    @TableField("batch_id")
    private UUID batchId;

    /** 所在猪栏ID */
    @TableField("pen_id")
    private UUID penId;

    /** 入栏生效时间 */
    @TableField("from_at")
    private OffsetDateTime fromAt;

    /** 离栏生效时间 */
    @TableField("to_at")
    private OffsetDateTime toAt;

    /** 入栏流水ID */
    @TableField("inbound_id")
    private UUID inboundId;

    /** 出栏流水ID */
    @TableField("outbound_id")
    private UUID outboundId;

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }

    public UUID getFarmId() { return farmId; }
    public void setFarmId(UUID farmId) { this.farmId = farmId; }

    public UUID getAnimalId() { return animalId; }
    public void setAnimalId(UUID animalId) { this.animalId = animalId; }

    public UUID getBatchId() { return batchId; }
    public void setBatchId(UUID batchId) { this.batchId = batchId; }

    public UUID getPenId() { return penId; }
    public void setPenId(UUID penId) { this.penId = penId; }

    public OffsetDateTime getFromAt() { return fromAt; }
    public void setFromAt(OffsetDateTime fromAt) { this.fromAt = fromAt; }

    public OffsetDateTime getToAt() { return toAt; }
    public void setToAt(OffsetDateTime toAt) { this.toAt = toAt; }

    public UUID getInboundId() { return inboundId; }
    public void setInboundId(UUID inboundId) { this.inboundId = inboundId; }

    public UUID getOutboundId() { return outboundId; }
    public void setOutboundId(UUID outboundId) { this.outboundId = outboundId; }
}
