package com.linyi.pighealth.farm.entity;

import com.baomidou.mybatisplus.annotation.*;
import java.time.*;
import java.util.UUID;

@TableName(value = "animal_weight", autoResultMap = true)
public class AnimalWeightEntity {
    /** 称重记录编号 */
    @TableId(value = "id", type = IdType.INPUT)
    private UUID id;
    public UUID getId() { return id; }
    public void setId(UUID value) { this.id = value; }

    /** 猪场编号 */
    @TableField("farm_id")
    private UUID farmId;
    public UUID getFarmId() { return farmId; }
    public void setFarmId(UUID value) { this.farmId = value; }

    /** 个体编号 */
    @TableField("animal_id")
    private UUID animalId;
    public UUID getAnimalId() { return animalId; }
    public void setAnimalId(UUID value) { this.animalId = value; }

    /** 称重时归属编号 */
    @TableField("assignment_id")
    private UUID assignmentId;
    public UUID getAssignmentId() { return assignmentId; }
    public void setAssignmentId(UUID value) { this.assignmentId = value; }

    /** 重量（千克） */
    @TableField("kg")
    private java.math.BigDecimal kg;
    public java.math.BigDecimal getKg() { return kg; }
    public void setKg(java.math.BigDecimal value) { this.kg = value; }

    /** 登记时刻 */
    @TableField("measured_at")
    private OffsetDateTime measuredAt;
    public OffsetDateTime getMeasuredAt() { return measuredAt; }
    public void setMeasuredAt(OffsetDateTime value) { this.measuredAt = value; }

    /** 登记人 */
    @TableField("actor")
    private UUID actor;
    public UUID getActor() { return actor; }
    public void setActor(UUID value) { this.actor = value; }
}
