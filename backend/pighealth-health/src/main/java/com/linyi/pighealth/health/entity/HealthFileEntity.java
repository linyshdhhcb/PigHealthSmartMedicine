package com.linyi.pighealth.health.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.OffsetDateTime;
import java.util.UUID;

/** 现场健康附件。仅用于持久层，不直接作为 API 响应。 */
@TableName(value = "health_file", autoResultMap = true)
public class HealthFileEntity {
    /** 主键ID */
    @TableId(value = "id", type = IdType.INPUT)
    private UUID id;

    /** 所属猪场ID */
    @TableField("farm_id")
    private UUID farmId;

    /** 附件上传人账号ID */
    @TableField("owner_id")
    private UUID ownerId;

    /** 附件内容摘要 */
    @TableField("digest")
    private String digest;

    /** 文件大小（字节） */
    @TableField("size_bytes")
    private Integer sizeBytes;

    /** 附件媒体类型 */
    @TableField("media_type")
    private String mediaType;

    /** 创建时间 */
    @TableField("created_at")
    private OffsetDateTime createdAt;

    /** 异常记录ID */
    @TableField("incident_id")
    private UUID incidentId;

    /** 异常补充材料ID */
    @TableField("supplement_id")
    private UUID supplementId;

    /** 处置执行记录ID */
    @TableField("execution_record_id")
    private UUID executionRecordId;

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }

    public UUID getFarmId() { return farmId; }
    public void setFarmId(UUID farmId) { this.farmId = farmId; }

    public UUID getOwnerId() { return ownerId; }
    public void setOwnerId(UUID ownerId) { this.ownerId = ownerId; }

    public String getDigest() { return digest; }
    public void setDigest(String digest) { this.digest = digest; }

    public Integer getSizeBytes() { return sizeBytes; }
    public void setSizeBytes(Integer sizeBytes) { this.sizeBytes = sizeBytes; }

    public String getMediaType() { return mediaType; }
    public void setMediaType(String mediaType) { this.mediaType = mediaType; }

    public OffsetDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(OffsetDateTime createdAt) { this.createdAt = createdAt; }

    public UUID getIncidentId() { return incidentId; }
    public void setIncidentId(UUID incidentId) { this.incidentId = incidentId; }

    public UUID getSupplementId() { return supplementId; }
    public void setSupplementId(UUID supplementId) { this.supplementId = supplementId; }

    public UUID getExecutionRecordId() { return executionRecordId; }
    public void setExecutionRecordId(UUID executionRecordId) { this.executionRecordId = executionRecordId; }
}
