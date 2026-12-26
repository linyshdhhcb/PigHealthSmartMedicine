package com.linyi.pighealth.knowledge.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.OffsetDateTime;
import java.util.UUID;

/** 知识文档版本。仅用于持久层，不直接作为 API 响应。 */
@TableName(value = "document_revision", autoResultMap = true)
public class DocumentRevisionEntity {
    /** 主键ID */
    @TableId(value = "id", type = IdType.INPUT)
    private UUID id;

    /** 所属猪场ID */
    @TableField("farm_id")
    private UUID farmId;

    /** 数据范围标识 */
    @TableField("scope_key")
    private String scopeKey;

    /** 来源对象ID */
    @TableField("source_id")
    private UUID sourceId;

    /** 业务修订版本号 */
    @TableField("revision")
    private Integer revision;

    /** 业务标题 */
    @TableField("title")
    private String title;

    /** 知识原始文件ID */
    @TableField("original_file_id")
    private UUID originalFileId;

    /** 原文内容摘要 */
    @TableField("content_digest")
    private String contentDigest;

    /** 文档解析配置快照 */
    @TableField("extraction_profile")
    private String extractionProfile;

    /** 提交人账号ID */
    @TableField("submitted_by")
    private UUID submittedBy;

    /** 文档审核与发布状态 */
    @TableField("status")
    private String status;

    /** 创建时间 */
    @TableField("created_at")
    private OffsetDateTime createdAt;

    /** 乐观锁数据版本 */
    @TableField("row_version")
    private Long rowVersion;

    /** 资料主题 */
    @TableField("topic")
    private String topic;
    public String getTopic() { return topic; }
    public void setTopic(String value) { this.topic = value; }
    /** 有效期末日 */
    @TableField("valid_until")
    private java.time.LocalDate validUntil;
    public java.time.LocalDate getValidUntil() { return validUntil; }
    public void setValidUntil(java.time.LocalDate value) { this.validUntil = value; }
    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }

    public UUID getFarmId() { return farmId; }
    public void setFarmId(UUID farmId) { this.farmId = farmId; }

    public String getScopeKey() { return scopeKey; }
    public void setScopeKey(String scopeKey) { this.scopeKey = scopeKey; }

    public UUID getSourceId() { return sourceId; }
    public void setSourceId(UUID sourceId) { this.sourceId = sourceId; }

    public Integer getRevision() { return revision; }
    public void setRevision(Integer revision) { this.revision = revision; }

    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }

    public UUID getOriginalFileId() { return originalFileId; }
    public void setOriginalFileId(UUID originalFileId) { this.originalFileId = originalFileId; }

    public String getContentDigest() { return contentDigest; }
    public void setContentDigest(String contentDigest) { this.contentDigest = contentDigest; }

    public String getExtractionProfile() { return extractionProfile; }
    public void setExtractionProfile(String extractionProfile) { this.extractionProfile = extractionProfile; }

    public UUID getSubmittedBy() { return submittedBy; }
    public void setSubmittedBy(UUID submittedBy) { this.submittedBy = submittedBy; }

    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }

    public OffsetDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(OffsetDateTime createdAt) { this.createdAt = createdAt; }

    public Long getRowVersion() { return rowVersion; }
    public void setRowVersion(Long rowVersion) { this.rowVersion = rowVersion; }
}
