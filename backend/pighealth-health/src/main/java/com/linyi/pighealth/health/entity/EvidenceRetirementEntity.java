package com.linyi.pighealth.health.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.OffsetDateTime;
import java.util.UUID;

/** 未绑定附件回收记录。仅用于持久层，不直接作为 API 响应。 */
@TableName(value = "evidence_retirement", autoResultMap = true)
public class EvidenceRetirementEntity {
    /** 待回收现场附件ID */
    @TableId(value = "file_id", type = IdType.INPUT)
    private UUID fileId;

    /** 所属猪场ID */
    @TableField("farm_id")
    private UUID farmId;

    /** 原文件上传时间 */
    @TableField("uploaded_at")
    private OffsetDateTime uploadedAt;

    /** 进入回收流程的时间 */
    @TableField("retired_at")
    private OffsetDateTime retiredAt;

    /** 累计尝试次数 */
    @TableField("attempts")
    private Integer attempts;

    /** 下次回收尝试时间 */
    @TableField("retry_at")
    private OffsetDateTime retryAt;

    /** 实际删除时间 */
    @TableField("removed_at")
    private OffsetDateTime removedAt;

    public UUID getFileId() { return fileId; }
    public void setFileId(UUID fileId) { this.fileId = fileId; }

    public UUID getFarmId() { return farmId; }
    public void setFarmId(UUID farmId) { this.farmId = farmId; }

    public OffsetDateTime getUploadedAt() { return uploadedAt; }
    public void setUploadedAt(OffsetDateTime uploadedAt) { this.uploadedAt = uploadedAt; }

    public OffsetDateTime getRetiredAt() { return retiredAt; }
    public void setRetiredAt(OffsetDateTime retiredAt) { this.retiredAt = retiredAt; }

    public Integer getAttempts() { return attempts; }
    public void setAttempts(Integer attempts) { this.attempts = attempts; }

    public OffsetDateTime getRetryAt() { return retryAt; }
    public void setRetryAt(OffsetDateTime retryAt) { this.retryAt = retryAt; }

    public OffsetDateTime getRemovedAt() { return removedAt; }
    public void setRemovedAt(OffsetDateTime removedAt) { this.removedAt = removedAt; }
}
