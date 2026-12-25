package com.linyi.pighealth.farm.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import java.util.UUID;

/** 批次分栏存栏余额。仅用于持久层，不直接作为 API 响应。 复合主键：使用显式 Mapper XML，不使用通用单主键 CRUD。 */
@TableName(value = "batch_balance", autoResultMap = true)
public class BatchBalanceEntity {
    /** 所属猪场ID */
    @TableField("farm_id")
    private UUID farmId;

    /** 猪群批次ID */
    @TableField("batch_id")
    private UUID batchId;

    /** 所在猪栏ID */
    @TableField("pen_id")
    private UUID penId;

    /** 实际存栏头数 */
    @TableField("head_count")
    private Integer headCount;

    /** 栏位库存并发控制版本 */
    @TableField("location_version")
    private Long locationVersion;

    public UUID getFarmId() { return farmId; }
    public void setFarmId(UUID farmId) { this.farmId = farmId; }

    public UUID getBatchId() { return batchId; }
    public void setBatchId(UUID batchId) { this.batchId = batchId; }

    public UUID getPenId() { return penId; }
    public void setPenId(UUID penId) { this.penId = penId; }

    public Integer getHeadCount() { return headCount; }
    public void setHeadCount(Integer headCount) { this.headCount = headCount; }

    public Long getLocationVersion() { return locationVersion; }
    public void setLocationVersion(Long locationVersion) { this.locationVersion = locationVersion; }
}
