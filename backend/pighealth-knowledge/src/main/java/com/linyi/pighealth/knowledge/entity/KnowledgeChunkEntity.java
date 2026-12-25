package com.linyi.pighealth.knowledge.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.linyi.pighealth.common.persistence.PostgresTextTypeHandler;
import java.util.UUID;

/** 知识文档分块。仅用于持久层，不直接作为 API 响应。 */
@TableName(value = "knowledge_chunk", autoResultMap = true)
public class KnowledgeChunkEntity {
    /** 主键ID */
    @TableId(value = "id", type = IdType.INPUT)
    private UUID id;

    /** 文档版本ID */
    @TableField("revision_id")
    private UUID revisionId;

    /** 文档内分块顺序 */
    @TableField("ordinal")
    private Integer ordinal;

    /** 上游解析分块标识 */
    @TableField("upstream_chunk_id")
    private String upstreamChunkId;

    /** 分块内容类型 */
    @TableField("kind")
    private String kind;

    /** 分块所在标题路径 */
    @TableField(value = "heading_path", typeHandler = PostgresTextTypeHandler.class)
    private String headingPath;

    /** 正文内容 */
    @TableField("body")
    private String body;

    /** 向量化输入文本 */
    @TableField("embedding_input")
    private String embeddingInput;

    /** 输入文本摘要 */
    @TableField("input_digest")
    private String inputDigest;

    /** 原文页码与位置范围 */
    @TableField(value = "source_ranges", typeHandler = PostgresTextTypeHandler.class)
    private String sourceRanges;

    /** 预计令牌数量 */
    @TableField("estimated_tokens")
    private Integer estimatedTokens;

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }

    public UUID getRevisionId() { return revisionId; }
    public void setRevisionId(UUID revisionId) { this.revisionId = revisionId; }

    public Integer getOrdinal() { return ordinal; }
    public void setOrdinal(Integer ordinal) { this.ordinal = ordinal; }

    public String getUpstreamChunkId() { return upstreamChunkId; }
    public void setUpstreamChunkId(String upstreamChunkId) { this.upstreamChunkId = upstreamChunkId; }

    public String getKind() { return kind; }
    public void setKind(String kind) { this.kind = kind; }

    public String getHeadingPath() { return headingPath; }
    public void setHeadingPath(String headingPath) { this.headingPath = headingPath; }

    public String getBody() { return body; }
    public void setBody(String body) { this.body = body; }

    public String getEmbeddingInput() { return embeddingInput; }
    public void setEmbeddingInput(String embeddingInput) { this.embeddingInput = embeddingInput; }

    public String getInputDigest() { return inputDigest; }
    public void setInputDigest(String inputDigest) { this.inputDigest = inputDigest; }

    public String getSourceRanges() { return sourceRanges; }
    public void setSourceRanges(String sourceRanges) { this.sourceRanges = sourceRanges; }

    public Integer getEstimatedTokens() { return estimatedTokens; }
    public void setEstimatedTokens(Integer estimatedTokens) { this.estimatedTokens = estimatedTokens; }
}
