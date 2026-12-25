package com.linyi.pighealth.clinical.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.OffsetDateTime;
import java.util.UUID;

/** 防疫目标历史版本。仅用于持久层，不直接作为 API 响应。 */
@TableName(value = "prevention_revision", autoResultMap = true)
public class PreventionRevisionEntity {
    /** 主键ID */
    @TableId(value = "id", type = IdType.INPUT)
    private UUID id;

    /** 所属猪场ID */
    @TableField("farm_id")
    private UUID farmId;

    /** 防疫执行目标ID */
    @TableField("target_id")
    private UUID targetId;

    /** 业务修订版本号 */
    @TableField("revision")
    private Integer revision;

    /** 所在猪栏ID */
    @TableField("pen_id")
    private UUID penId;

    /** 批次栏位存栏版本 */
    @TableField("location_version")
    private Long locationVersion;

    /** 改版时剩余目标头数 */
    @TableField("remaining")
    private Integer remaining;

    /** 业务时段开始时间 */
    @TableField("window_start")
    private OffsetDateTime windowStart;

    /** 业务时段结束时间 */
    @TableField("window_end")
    private OffsetDateTime windowEnd;

    /** 业务操作原因 */
    @TableField("reason")
    private String reason;

    /** 关联处方ID */
    @TableField("prescription_id")
    private UUID prescriptionId;

    /** 创建时间 */
    @TableField("created_at")
    private OffsetDateTime createdAt;

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }

    public UUID getFarmId() { return farmId; }
    public void setFarmId(UUID farmId) { this.farmId = farmId; }

    public UUID getTargetId() { return targetId; }
    public void setTargetId(UUID targetId) { this.targetId = targetId; }

    public Integer getRevision() { return revision; }
    public void setRevision(Integer revision) { this.revision = revision; }

    public UUID getPenId() { return penId; }
    public void setPenId(UUID penId) { this.penId = penId; }

    public Long getLocationVersion() { return locationVersion; }
    public void setLocationVersion(Long locationVersion) { this.locationVersion = locationVersion; }

    public Integer getRemaining() { return remaining; }
    public void setRemaining(Integer remaining) { this.remaining = remaining; }

    public OffsetDateTime getWindowStart() { return windowStart; }
    public void setWindowStart(OffsetDateTime windowStart) { this.windowStart = windowStart; }

    public OffsetDateTime getWindowEnd() { return windowEnd; }
    public void setWindowEnd(OffsetDateTime windowEnd) { this.windowEnd = windowEnd; }

    public String getReason() { return reason; }
    public void setReason(String reason) { this.reason = reason; }

    public UUID getPrescriptionId() { return prescriptionId; }
    public void setPrescriptionId(UUID prescriptionId) { this.prescriptionId = prescriptionId; }

    public OffsetDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(OffsetDateTime createdAt) { this.createdAt = createdAt; }
}
