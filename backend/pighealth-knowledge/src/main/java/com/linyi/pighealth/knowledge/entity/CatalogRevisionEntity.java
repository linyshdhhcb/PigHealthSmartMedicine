package com.linyi.pighealth.knowledge.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.OffsetDateTime;
import java.util.UUID;

/** 疾病兽药目录版本。仅用于持久层，不直接作为 API 响应。 */
@TableName(value = "catalog_revision", autoResultMap = true)
public class CatalogRevisionEntity {
    /** 主键ID */
    @TableId(value = "id", type = IdType.INPUT)
    private UUID id;

    /** 目录版本类别（疾病或兽药） */
    @TableField("kind")
    private String kind;

    /** 目录条目ID */
    @TableField("entry_id")
    private UUID entryId;

    /** 目录修订版本号 */
    @TableField("revision")
    private Integer revision;

    /** 目录分类ID */
    @TableField("category_id")
    private UUID categoryId;

    /** 业务标题 */
    @TableField("title")
    private String title;

    /** 别名 */
    @TableField("aliases")
    private String aliases;

    /** 内容摘要 */
    @TableField("summary")
    private String summary;

    /** 注意事项 */
    @TableField("cautions")
    private String cautions;

    /** 提交人账号ID */
    @TableField("submitted_by")
    private UUID submittedBy;

    /** 复核人账号ID */
    @TableField("reviewer_id")
    private UUID reviewerId;

    /** 原授权记录ID */
    @TableField("grant_id")
    private UUID grantId;

    /** 专业复核截止时间 */
    @TableField("expires_at")
    private OffsetDateTime expiresAt;

    /** 目录审核与发布状态 */
    @TableField("status")
    private String status;

    /** 复核决定原因 */
    @TableField("review_reason")
    private String reviewReason;

    /** 变更原因 */
    @TableField("change_reason")
    private String changeReason;

    /** 乐观锁数据版本 */
    @TableField("row_version")
    private Long rowVersion;

    /** 创建时间 */
    @TableField("created_at")
    private OffsetDateTime createdAt;

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }

    public String getKind() { return kind; }
    public void setKind(String kind) { this.kind = kind; }

    public UUID getEntryId() { return entryId; }
    public void setEntryId(UUID entryId) { this.entryId = entryId; }

    public Integer getRevision() { return revision; }
    public void setRevision(Integer revision) { this.revision = revision; }

    public UUID getCategoryId() { return categoryId; }
    public void setCategoryId(UUID categoryId) { this.categoryId = categoryId; }

    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }

    public String getAliases() { return aliases; }
    public void setAliases(String aliases) { this.aliases = aliases; }

    public String getSummary() { return summary; }
    public void setSummary(String summary) { this.summary = summary; }

    public String getCautions() { return cautions; }
    public void setCautions(String cautions) { this.cautions = cautions; }

    public UUID getSubmittedBy() { return submittedBy; }
    public void setSubmittedBy(UUID submittedBy) { this.submittedBy = submittedBy; }

    public UUID getReviewerId() { return reviewerId; }
    public void setReviewerId(UUID reviewerId) { this.reviewerId = reviewerId; }

    public UUID getGrantId() { return grantId; }
    public void setGrantId(UUID grantId) { this.grantId = grantId; }

    public OffsetDateTime getExpiresAt() { return expiresAt; }
    public void setExpiresAt(OffsetDateTime expiresAt) { this.expiresAt = expiresAt; }

    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }

    public String getReviewReason() { return reviewReason; }
    public void setReviewReason(String reviewReason) { this.reviewReason = reviewReason; }

    public String getChangeReason() { return changeReason; }
    public void setChangeReason(String changeReason) { this.changeReason = changeReason; }

    public Long getRowVersion() { return rowVersion; }
    public void setRowVersion(Long rowVersion) { this.rowVersion = rowVersion; }

    public OffsetDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(OffsetDateTime createdAt) { this.createdAt = createdAt; }
}
