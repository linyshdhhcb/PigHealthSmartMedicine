package com.linyi.pighealth.farm.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import java.util.UUID;

/** 生猪存栏变动明细。仅用于持久层，不直接作为 API 响应。 复合主键：使用显式 Mapper XML，不使用通用单主键 CRUD。 */
@TableName(value = "stock_entry", autoResultMap = true)
public class StockEntryEntity {
    /** 所属猪场ID */
    @TableField("farm_id")
    private UUID farmId;

    /** 存栏流水ID */
    @TableField("event_id")
    private UUID eventId;

    /** 猪群批次ID */
    @TableField("batch_id")
    private UUID batchId;

    /** 所在猪栏ID */
    @TableField("pen_id")
    private UUID penId;

    /** 存栏增减头数 */
    @TableField("delta")
    private Integer delta;

    /** 变动后的存栏头数 */
    @TableField("resulting_count")
    private Integer resultingCount;

    public UUID getFarmId() { return farmId; }
    public void setFarmId(UUID farmId) { this.farmId = farmId; }

    public UUID getEventId() { return eventId; }
    public void setEventId(UUID eventId) { this.eventId = eventId; }

    public UUID getBatchId() { return batchId; }
    public void setBatchId(UUID batchId) { this.batchId = batchId; }

    public UUID getPenId() { return penId; }
    public void setPenId(UUID penId) { this.penId = penId; }

    public Integer getDelta() { return delta; }
    public void setDelta(Integer delta) { this.delta = delta; }

    public Integer getResultingCount() { return resultingCount; }
    public void setResultingCount(Integer resultingCount) { this.resultingCount = resultingCount; }
}
