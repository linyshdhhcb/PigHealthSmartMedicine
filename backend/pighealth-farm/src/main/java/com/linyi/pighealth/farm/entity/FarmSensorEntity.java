package com.linyi.pighealth.farm.entity;

import com.baomidou.mybatisplus.annotation.*;
import java.time.*;
import java.util.UUID;

@TableName(value = "farm_sensor", autoResultMap = true)
public class FarmSensorEntity {
    /** 设备编号 */
    @TableId(value = "id", type = IdType.INPUT)
    private UUID id;
    public UUID getId() { return id; }
    public void setId(UUID value) { this.id = value; }

    /** 猪场编号 */
    @TableField("farm_id")
    private UUID farmId;
    public UUID getFarmId() { return farmId; }
    public void setFarmId(UUID value) { this.farmId = value; }

    /** 映射栏位 */
    @TableField("pen_id")
    private UUID penId;
    public UUID getPenId() { return penId; }
    public void setPenId(UUID value) { this.penId = value; }

    /** 设备编码 */
    @TableField("code")
    private String code;
    public String getCode() { return code; }
    public void setCode(String value) { this.code = value; }

    /** 采集指标 */
    @TableField("metric")
    private String metric;
    public String getMetric() { return metric; }
    public void setMetric(String value) { this.metric = value; }

    /** 时效分钟 */
    @TableField("max_age")
    private Integer maxAge;
    public Integer getMaxAge() { return maxAge; }
    public void setMaxAge(Integer value) { this.maxAge = value; }

    /** 登记时间 */
    @TableField("created_at")
    private OffsetDateTime createdAt;
    public OffsetDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(OffsetDateTime value) { this.createdAt = value; }
}
