package com.linyi.pighealth.farm.entity;

import com.baomidou.mybatisplus.annotation.*;
import java.time.*;
import java.util.UUID;

@TableName(value = "sensor_sample", autoResultMap = true)
public class SensorSampleEntity {
    /** 记录编号 */
    @TableId(value = "id", type = IdType.INPUT)
    private UUID id;
    public UUID getId() { return id; }
    public void setId(UUID value) { this.id = value; }

    /** 猪场编号 */
    @TableField("farm_id")
    private UUID farmId;
    public UUID getFarmId() { return farmId; }
    public void setFarmId(UUID value) { this.farmId = value; }

    /** 设备编号 */
    @TableField("sensor_id")
    private UUID sensorId;
    public UUID getSensorId() { return sensorId; }
    public void setSensorId(UUID value) { this.sensorId = value; }

    /** 采集时间 */
    @TableField("sampled_at")
    private OffsetDateTime sampledAt;
    public OffsetDateTime getSampledAt() { return sampledAt; }
    public void setSampledAt(OffsetDateTime value) { this.sampledAt = value; }

    /** 原始读数 */
    @TableField("reading")
    private java.math.BigDecimal reading;
    public java.math.BigDecimal getReading() { return reading; }
    public void setReading(java.math.BigDecimal value) { this.reading = value; }

    /** 质量标记 */
    @TableField("quality")
    private String quality;
    public String getQuality() { return quality; }
    public void setQuality(String value) { this.quality = value; }

    /** 导入时间 */
    @TableField("received_at")
    private OffsetDateTime receivedAt;
    public OffsetDateTime getReceivedAt() { return receivedAt; }
    public void setReceivedAt(OffsetDateTime value) { this.receivedAt = value; }

    /** 导入人 */
    @TableField("actor")
    private UUID actor;
    public UUID getActor() { return actor; }
    public void setActor(UUID value) { this.actor = value; }
}
