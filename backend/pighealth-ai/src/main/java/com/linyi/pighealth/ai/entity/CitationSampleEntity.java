package com.linyi.pighealth.ai.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.OffsetDateTime;
import java.util.UUID;

/** 检索实验引用抽检记录。仅用于持久层，不直接作为 API 响应。 */
@TableName(value = "citation_sample", autoResultMap = true)
public class CitationSampleEntity {
    /** 主键ID */
    @TableId(value = "id", type = IdType.INPUT)
    private UUID id;

    /** 检索实验ID */
    @TableField("experiment_id")
    private UUID experimentId;

    /** 抽检问题 */
    @TableField("question")
    private Integer question;

    /** 检索方法 */
    @TableField("method")
    private String method;

    /** 检索结果名次 */
    @TableField("rank")
    private Integer rank;

    /** 知识分块ID */
    @TableField("chunk_id")
    private UUID chunkId;

    /** 人工判断引用是否支持答案 */
    @TableField("supported")
    private Boolean supported;

    /** 操作者账号ID */
    @TableField("actor")
    private UUID actor;

    /** 创建时间 */
    @TableField("created_at")
    private OffsetDateTime createdAt;

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }

    public UUID getExperimentId() { return experimentId; }
    public void setExperimentId(UUID experimentId) { this.experimentId = experimentId; }

    public Integer getQuestion() { return question; }
    public void setQuestion(Integer question) { this.question = question; }

    public String getMethod() { return method; }
    public void setMethod(String method) { this.method = method; }

    public Integer getRank() { return rank; }
    public void setRank(Integer rank) { this.rank = rank; }

    public UUID getChunkId() { return chunkId; }
    public void setChunkId(UUID chunkId) { this.chunkId = chunkId; }

    public Boolean getSupported() { return supported; }
    public void setSupported(Boolean supported) { this.supported = supported; }

    public UUID getActor() { return actor; }
    public void setActor(UUID actor) { this.actor = actor; }

    public OffsetDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(OffsetDateTime createdAt) { this.createdAt = createdAt; }
}
