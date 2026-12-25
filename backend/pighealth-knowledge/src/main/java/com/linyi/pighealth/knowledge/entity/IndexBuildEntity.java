package com.linyi.pighealth.knowledge.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.OffsetDateTime;
import java.util.UUID;

/** 知识索引构建版本。仅用于持久层，不直接作为 API 响应。 */
@TableName(value = "index_build", autoResultMap = true)
public class IndexBuildEntity {
    /** 主键ID */
    @TableId(value = "id", type = IdType.INPUT)
    private UUID id;

    /** 知识来源ID */
    @TableField("source_id")
    private UUID sourceId;

    /** 文档版本ID */
    @TableField("revision_id")
    private UUID revisionId;

    /** 关联文档复核记录ID */
    @TableField("review_id")
    private UUID reviewId;

    /** 索引构建代数 */
    @TableField("generation")
    private Integer generation;

    /** 索引构建参数快照 */
    @TableField("profile")
    private String profile;

    /** 预期写入分块数 */
    @TableField("expected_count")
    private Integer expectedCount;

    /** 索引构建状态 */
    @TableField("status")
    private String status;

    /** 索引校验通过时间 */
    @TableField("validated_at")
    private OffsetDateTime validatedAt;

    /** 创建人账号ID */
    @TableField("created_by")
    private UUID createdBy;

    /** 创建时间 */
    @TableField("created_at")
    private OffsetDateTime createdAt;

    /** 向量维度 */
    @TableField("dimensions")
    private Integer dimensions;

    /** 嵌入模型配置ID */
    @TableField("embedding_profile_id")
    private UUID embeddingProfileId;

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }

    public UUID getSourceId() { return sourceId; }
    public void setSourceId(UUID sourceId) { this.sourceId = sourceId; }

    public UUID getRevisionId() { return revisionId; }
    public void setRevisionId(UUID revisionId) { this.revisionId = revisionId; }

    public UUID getReviewId() { return reviewId; }
    public void setReviewId(UUID reviewId) { this.reviewId = reviewId; }

    public Integer getGeneration() { return generation; }
    public void setGeneration(Integer generation) { this.generation = generation; }

    public String getProfile() { return profile; }
    public void setProfile(String profile) { this.profile = profile; }

    public Integer getExpectedCount() { return expectedCount; }
    public void setExpectedCount(Integer expectedCount) { this.expectedCount = expectedCount; }

    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }

    public OffsetDateTime getValidatedAt() { return validatedAt; }
    public void setValidatedAt(OffsetDateTime validatedAt) { this.validatedAt = validatedAt; }

    public UUID getCreatedBy() { return createdBy; }
    public void setCreatedBy(UUID createdBy) { this.createdBy = createdBy; }

    public OffsetDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(OffsetDateTime createdAt) { this.createdAt = createdAt; }

    public Integer getDimensions() { return dimensions; }
    public void setDimensions(Integer dimensions) { this.dimensions = dimensions; }

    public UUID getEmbeddingProfileId() { return embeddingProfileId; }
    public void setEmbeddingProfileId(UUID embeddingProfileId) { this.embeddingProfileId = embeddingProfileId; }
}
