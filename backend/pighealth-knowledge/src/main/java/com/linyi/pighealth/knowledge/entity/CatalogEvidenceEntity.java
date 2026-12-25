package com.linyi.pighealth.knowledge.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import java.util.UUID;

/** 目录版本证据关联。仅用于持久层，不直接作为 API 响应。 复合主键：使用显式 Mapper XML，不使用通用单主键 CRUD。 */
@TableName(value = "catalog_evidence", autoResultMap = true)
public class CatalogEvidenceEntity {
    /** 目录版本ID */
    @TableField("catalog_id")
    private UUID catalogId;

    /** 关联知识文档版本ID */
    @TableField("revision_id")
    private UUID revisionId;

    /** 索引构建ID */
    @TableField("build_id")
    private UUID buildId;

    /** 知识分块ID */
    @TableField("chunk_id")
    private UUID chunkId;

    public UUID getCatalogId() { return catalogId; }
    public void setCatalogId(UUID catalogId) { this.catalogId = catalogId; }

    public UUID getRevisionId() { return revisionId; }
    public void setRevisionId(UUID revisionId) { this.revisionId = revisionId; }

    public UUID getBuildId() { return buildId; }
    public void setBuildId(UUID buildId) { this.buildId = buildId; }

    public UUID getChunkId() { return chunkId; }
    public void setChunkId(UUID chunkId) { this.chunkId = chunkId; }
}
