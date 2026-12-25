package com.linyi.pighealth.knowledge.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.OffsetDateTime;
import java.util.UUID;

/** 知识来源当前发布版本。仅用于持久层，不直接作为 API 响应。 */
@TableName(value = "active_publication", autoResultMap = true)
public class ActivePublicationEntity {
    /** 知识来源ID */
    @TableId(value = "source_id", type = IdType.INPUT)
    private UUID sourceId;

    /** 当前发布文档版本ID */
    @TableField("revision_id")
    private UUID revisionId;

    /** 索引构建ID */
    @TableField("build_id")
    private UUID buildId;

    /** 发布时间 */
    @TableField("published_at")
    private OffsetDateTime publishedAt;

    /** 发布人账号ID */
    @TableField("published_by")
    private UUID publishedBy;

    public UUID getSourceId() { return sourceId; }
    public void setSourceId(UUID sourceId) { this.sourceId = sourceId; }

    public UUID getRevisionId() { return revisionId; }
    public void setRevisionId(UUID revisionId) { this.revisionId = revisionId; }

    public UUID getBuildId() { return buildId; }
    public void setBuildId(UUID buildId) { this.buildId = buildId; }

    public OffsetDateTime getPublishedAt() { return publishedAt; }
    public void setPublishedAt(OffsetDateTime publishedAt) { this.publishedAt = publishedAt; }

    public UUID getPublishedBy() { return publishedBy; }
    public void setPublishedBy(UUID publishedBy) { this.publishedBy = publishedBy; }
}
