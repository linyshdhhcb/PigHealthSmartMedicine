package com.linyi.pighealth.health.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.linyi.pighealth.common.persistence.PostgresTextTypeHandler;
import java.time.OffsetDateTime;
import java.util.UUID;

/** 健康异常上报。仅用于持久层，不直接作为 API 响应。 */
@TableName(value = "incident", autoResultMap = true)
public class IncidentEntity {
    /** 主键ID */
    @TableId(value = "id", type = IdType.INPUT)
    private UUID id;

    /** 所属猪场ID */
    @TableField("farm_id")
    private UUID farmId;

    /** 关联巡检记录ID */
    @TableField("record_id")
    private UUID recordId;

    /** 异常上报人账号ID */
    @TableField("reporter")
    private UUID reporter;

    /** 猪群批次ID */
    @TableField("batch_id")
    private UUID batchId;

    /** 所在猪栏ID */
    @TableField("pen_id")
    private UUID penId;

    /** 所属猪舍ID */
    @TableField("house_id")
    private UUID houseId;

    /** 事发时存栏位置快照 */
    @TableField(value = "snapshot", typeHandler = PostgresTextTypeHandler.class)
    private String snapshot;

    /** 实际事件发生时间 */
    @TableField("occurred_at")
    private OffsetDateTime occurredAt;

    /** 服务端接收时间 */
    @TableField("received_at")
    private OffsetDateTime receivedAt;

    /** 受影响生猪头数 */
    @TableField("affected_count")
    private Integer affectedCount;

    /** 受影响数量是否未知 */
    @TableField("count_unknown")
    private Boolean countUnknown;

    /** 数量差异说明 */
    @TableField("discrepancy")
    private String discrepancy;

    /** 优先级 */
    @TableField("priority")
    private String priority;

    /** 业务描述 */
    @TableField("description")
    private String description;

    /** 附件是否待补传 */
    @TableField("attachment_pending")
    private Boolean attachmentPending;

    /** 异常处理状态 */
    @TableField("status")
    private String status;

    /** 首次接诊时间 */
    @TableField("first_accepted_at")
    private OffsetDateTime firstAcceptedAt;

    /** 判重关联的原异常ID */
    @TableField("duplicate_of_id")
    private UUID duplicateOfId;

    /** 处理反馈 */
    @TableField("feedback")
    private String feedback;

    /** 关闭时间 */
    @TableField("closed_at")
    private OffsetDateTime closedAt;

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }

    public UUID getFarmId() { return farmId; }
    public void setFarmId(UUID farmId) { this.farmId = farmId; }

    public UUID getRecordId() { return recordId; }
    public void setRecordId(UUID recordId) { this.recordId = recordId; }

    public UUID getReporter() { return reporter; }
    public void setReporter(UUID reporter) { this.reporter = reporter; }

    public UUID getBatchId() { return batchId; }
    public void setBatchId(UUID batchId) { this.batchId = batchId; }

    public UUID getPenId() { return penId; }
    public void setPenId(UUID penId) { this.penId = penId; }

    public UUID getHouseId() { return houseId; }
    public void setHouseId(UUID houseId) { this.houseId = houseId; }

    public String getSnapshot() { return snapshot; }
    public void setSnapshot(String snapshot) { this.snapshot = snapshot; }

    public OffsetDateTime getOccurredAt() { return occurredAt; }
    public void setOccurredAt(OffsetDateTime occurredAt) { this.occurredAt = occurredAt; }

    public OffsetDateTime getReceivedAt() { return receivedAt; }
    public void setReceivedAt(OffsetDateTime receivedAt) { this.receivedAt = receivedAt; }

    public Integer getAffectedCount() { return affectedCount; }
    public void setAffectedCount(Integer affectedCount) { this.affectedCount = affectedCount; }

    public Boolean getCountUnknown() { return countUnknown; }
    public void setCountUnknown(Boolean countUnknown) { this.countUnknown = countUnknown; }

    public String getDiscrepancy() { return discrepancy; }
    public void setDiscrepancy(String discrepancy) { this.discrepancy = discrepancy; }

    public String getPriority() { return priority; }
    public void setPriority(String priority) { this.priority = priority; }

    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }

    public Boolean getAttachmentPending() { return attachmentPending; }
    public void setAttachmentPending(Boolean attachmentPending) { this.attachmentPending = attachmentPending; }

    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }

    public OffsetDateTime getFirstAcceptedAt() { return firstAcceptedAt; }
    public void setFirstAcceptedAt(OffsetDateTime firstAcceptedAt) { this.firstAcceptedAt = firstAcceptedAt; }

    public UUID getDuplicateOfId() { return duplicateOfId; }
    public void setDuplicateOfId(UUID duplicateOfId) { this.duplicateOfId = duplicateOfId; }

    public String getFeedback() { return feedback; }
    public void setFeedback(String feedback) { this.feedback = feedback; }

    public OffsetDateTime getClosedAt() { return closedAt; }
    public void setClosedAt(OffsetDateTime closedAt) { this.closedAt = closedAt; }
}
