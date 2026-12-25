package com.linyi.pighealth.farm.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.OffsetDateTime;
import java.util.UUID;

/** 生猪存栏变动流水。仅用于持久层，不直接作为 API 响应。 */
@TableName(value = "stock_event", autoResultMap = true)
public class StockEventEntity {
    /** 主键ID */
    @TableId(value = "id", type = IdType.INPUT)
    private UUID id;

    /** 所属猪场ID */
    @TableField("farm_id")
    private UUID farmId;

    /** 操作者账号ID */
    @TableField("actor")
    private UUID actor;

    /** 操作发生时间 */
    @TableField("happened_at")
    private OffsetDateTime happenedAt;

    /** 业务操作原因 */
    @TableField("reason")
    private String reason;

    /** 业务类型 */
    @TableField("type")
    private String type;

    /** 被更正的原流水ID */
    @TableField("corrects_id")
    private UUID correctsId;

    /** 更正后的变动数量 */
    @TableField("corrected_count")
    private Integer correctedCount;

    /** 更正序号 */
    @TableField("correction_no")
    private Long correctionNo;

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }

    public UUID getFarmId() { return farmId; }
    public void setFarmId(UUID farmId) { this.farmId = farmId; }

    public UUID getActor() { return actor; }
    public void setActor(UUID actor) { this.actor = actor; }

    public OffsetDateTime getHappenedAt() { return happenedAt; }
    public void setHappenedAt(OffsetDateTime happenedAt) { this.happenedAt = happenedAt; }

    public String getReason() { return reason; }
    public void setReason(String reason) { this.reason = reason; }

    public String getType() { return type; }
    public void setType(String type) { this.type = type; }

    public UUID getCorrectsId() { return correctsId; }
    public void setCorrectsId(UUID correctsId) { this.correctsId = correctsId; }

    public Integer getCorrectedCount() { return correctedCount; }
    public void setCorrectedCount(Integer correctedCount) { this.correctedCount = correctedCount; }

    public Long getCorrectionNo() { return correctionNo; }
    public void setCorrectionNo(Long correctionNo) { this.correctionNo = correctionNo; }
}
