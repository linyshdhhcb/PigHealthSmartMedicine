package com.linyi.pighealth.clinical.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.OffsetDateTime;
import java.util.UUID;

/** AI 采纳依据变更提醒。仅用于持久层，不直接作为 API 响应。 */
@TableName(value = "adoption_warning", autoResultMap = true)
public class AdoptionWarningEntity {
    /** 需重新核对的采纳记录ID */
    @TableId(value = "adoption_id", type = IdType.INPUT)
    private UUID adoptionId;

    /** 创建时间 */
    @TableField("created_at")
    private OffsetDateTime createdAt;

    public UUID getAdoptionId() { return adoptionId; }
    public void setAdoptionId(UUID adoptionId) { this.adoptionId = adoptionId; }

    public OffsetDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(OffsetDateTime createdAt) { this.createdAt = createdAt; }
}
