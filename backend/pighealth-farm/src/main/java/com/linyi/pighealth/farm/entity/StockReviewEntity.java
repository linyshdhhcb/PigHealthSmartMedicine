package com.linyi.pighealth.farm.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.linyi.pighealth.common.persistence.PostgresTextTypeHandler;
import java.time.OffsetDateTime;
import java.util.UUID;

/** 历史存栏更正核查。仅用于持久层，不直接作为 API 响应。 */
@TableName(value = "stock_review", autoResultMap = true)
public class StockReviewEntity {
    /** 主键ID */
    @TableId(value = "id", type = IdType.INPUT)
    private UUID id;

    /** 所属猪场ID */
    @TableField("farm_id")
    private UUID farmId;

    /** 存栏流水ID */
    @TableField("event_id")
    private UUID eventId;

    /** 申请人账号ID */
    @TableField("requested_by")
    private UUID requestedBy;

    /** 申请时间 */
    @TableField("requested_at")
    private OffsetDateTime requestedAt;

    /** 核查时有效变动头数 */
    @TableField("effective_count")
    private Integer effectiveCount;

    /** 申请更正后的变动头数 */
    @TableField("proposed_count")
    private Integer proposedCount;

    /** 业务操作原因 */
    @TableField("reason")
    private String reason;

    /** 申请时数据快照 */
    @TableField(value = "initial_snapshot", typeHandler = PostgresTextTypeHandler.class)
    private String initialSnapshot;

    /** 业务状态 */
    @TableField("status")
    private String status;

    /** 乐观锁数据版本 */
    @TableField("row_version")
    private Long rowVersion;

    /** 处理人账号ID */
    @TableField("resolved_by")
    private UUID resolvedBy;

    /** 处理完成时间 */
    @TableField("resolved_at")
    private OffsetDateTime resolvedAt;

    /** 处理结果说明 */
    @TableField("resolution")
    private String resolution;

    /** 核查最终快照 */
    @TableField(value = "final_snapshot", typeHandler = PostgresTextTypeHandler.class)
    private String finalSnapshot;

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }

    public UUID getFarmId() { return farmId; }
    public void setFarmId(UUID farmId) { this.farmId = farmId; }

    public UUID getEventId() { return eventId; }
    public void setEventId(UUID eventId) { this.eventId = eventId; }

    public UUID getRequestedBy() { return requestedBy; }
    public void setRequestedBy(UUID requestedBy) { this.requestedBy = requestedBy; }

    public OffsetDateTime getRequestedAt() { return requestedAt; }
    public void setRequestedAt(OffsetDateTime requestedAt) { this.requestedAt = requestedAt; }

    public Integer getEffectiveCount() { return effectiveCount; }
    public void setEffectiveCount(Integer effectiveCount) { this.effectiveCount = effectiveCount; }

    public Integer getProposedCount() { return proposedCount; }
    public void setProposedCount(Integer proposedCount) { this.proposedCount = proposedCount; }

    public String getReason() { return reason; }
    public void setReason(String reason) { this.reason = reason; }

    public String getInitialSnapshot() { return initialSnapshot; }
    public void setInitialSnapshot(String initialSnapshot) { this.initialSnapshot = initialSnapshot; }

    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }

    public Long getRowVersion() { return rowVersion; }
    public void setRowVersion(Long rowVersion) { this.rowVersion = rowVersion; }

    public UUID getResolvedBy() { return resolvedBy; }
    public void setResolvedBy(UUID resolvedBy) { this.resolvedBy = resolvedBy; }

    public OffsetDateTime getResolvedAt() { return resolvedAt; }
    public void setResolvedAt(OffsetDateTime resolvedAt) { this.resolvedAt = resolvedAt; }

    public String getResolution() { return resolution; }
    public void setResolution(String resolution) { this.resolution = resolution; }

    public String getFinalSnapshot() { return finalSnapshot; }
    public void setFinalSnapshot(String finalSnapshot) { this.finalSnapshot = finalSnapshot; }
}
