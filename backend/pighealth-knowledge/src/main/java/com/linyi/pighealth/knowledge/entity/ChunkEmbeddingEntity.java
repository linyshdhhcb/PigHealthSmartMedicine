package com.linyi.pighealth.knowledge.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.linyi.pighealth.common.persistence.PostgresTextTypeHandler;
import java.util.UUID;

/** 知识分块向量。仅用于持久层，不直接作为 API 响应。 复合主键：使用显式 Mapper XML，不使用通用单主键 CRUD。 */
@TableName(value = "chunk_embedding", autoResultMap = true)
public class ChunkEmbeddingEntity {
    /** 索引构建ID */
    @TableField("build_id")
    private UUID buildId;

    /** 所属知识文档版本ID */
    @TableField("revision_id")
    private UUID revisionId;

    /** 知识分块ID */
    @TableField("chunk_id")
    private UUID chunkId;

    /** 分块嵌入向量 */
    @TableField(value = "embedding", typeHandler = PostgresTextTypeHandler.class)
    private String embedding;

    public UUID getBuildId() { return buildId; }
    public void setBuildId(UUID buildId) { this.buildId = buildId; }

    public UUID getRevisionId() { return revisionId; }
    public void setRevisionId(UUID revisionId) { this.revisionId = revisionId; }

    public UUID getChunkId() { return chunkId; }
    public void setChunkId(UUID chunkId) { this.chunkId = chunkId; }

    public String getEmbedding() { return embedding; }
    public void setEmbedding(String embedding) { this.embedding = embedding; }
}
