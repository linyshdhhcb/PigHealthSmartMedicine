package com.linyi.pighealth.knowledge.entity;

import com.baomidou.mybatisplus.annotation.*;
import java.time.OffsetDateTime;
import java.util.UUID;

/** 健康科普文章，仅用于持久层。 */
@TableName(value = "health_article", autoResultMap = true)
public class HealthArticleEntity {
    /** 文章主键 */
    @TableId(value = "id", type = IdType.INPUT)
    private UUID id;

    /** 文章标题 */
    @TableField("title")
    private String title;

    /** 文章分类 */
    @TableField("category")
    private String category;

    /** 文章摘要 */
    @TableField("summary")
    private String summary;

    /** 纯文本正文 */
    @TableField("body")
    private String body;

    /** 资料来源 */
    @TableField("source")
    private String source;

    /** 发布状态 */
    @TableField("status")
    private String status;

    /** 创建人账号 */
    @TableField("created_by")
    private UUID createdBy;

    /** 最近操作者账号 */
    @TableField("updated_by")
    private UUID updatedBy;

    /** 创建时间 */
    @TableField("created_at")
    private OffsetDateTime createdAt;

    /** 最近修改时间 */
    @TableField("updated_at")
    private OffsetDateTime updatedAt;

    /** 最近发布时间 */
    @TableField("published_at")
    private OffsetDateTime publishedAt;

    /** 乐观锁版本 */
    @TableField("row_version")
    private Long rowVersion;

    @TableField("cover_image_id")
    private UUID coverImageId;
    public UUID getCoverImageId() { return coverImageId; }
    public void setCoverImageId(UUID coverImageId) { this.coverImageId = coverImageId; }

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }
    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }
    public String getCategory() { return category; }
    public void setCategory(String category) { this.category = category; }
    public String getSummary() { return summary; }
    public void setSummary(String summary) { this.summary = summary; }
    public String getBody() { return body; }
    public void setBody(String body) { this.body = body; }
    public String getSource() { return source; }
    public void setSource(String source) { this.source = source; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public UUID getCreatedBy() { return createdBy; }
    public void setCreatedBy(UUID createdBy) { this.createdBy = createdBy; }
    public UUID getUpdatedBy() { return updatedBy; }
    public void setUpdatedBy(UUID updatedBy) { this.updatedBy = updatedBy; }
    public OffsetDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(OffsetDateTime createdAt) { this.createdAt = createdAt; }
    public OffsetDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(OffsetDateTime updatedAt) { this.updatedAt = updatedAt; }
    public OffsetDateTime getPublishedAt() { return publishedAt; }
    public void setPublishedAt(OffsetDateTime publishedAt) { this.publishedAt = publishedAt; }
    public Long getRowVersion() { return rowVersion; }
    public void setRowVersion(Long rowVersion) { this.rowVersion = rowVersion; }
}
