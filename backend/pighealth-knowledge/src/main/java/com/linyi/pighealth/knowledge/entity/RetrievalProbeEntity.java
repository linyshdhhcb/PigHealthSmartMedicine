package com.linyi.pighealth.knowledge.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.linyi.pighealth.common.persistence.PostgresTextTypeHandler;
import java.time.OffsetDateTime;
import java.util.UUID;

/** 索引检索抽检记录。仅用于持久层，不直接作为 API 响应。 */
@TableName(value = "retrieval_probe", autoResultMap = true)
public class RetrievalProbeEntity {
    /** 主键ID */
    @TableId(value = "id", type = IdType.INPUT)
    private UUID id;

    /** 索引构建ID */
    @TableField("build_id")
    private UUID buildId;

    /** 操作者账号ID */
    @TableField("actor_id")
    private UUID actorId;

    /** 检索测试查询词 */
    @TableField("query_text")
    private String queryText;

    /** 预期命中分块序号 */
    @TableField("expected_ordinal")
    private Integer expectedOrdinal;

    /** 检索抽检命中明细 */
    @TableField(value = "matches", typeHandler = PostgresTextTypeHandler.class)
    private String matches;

    /** 与同范围线上构建的排序对照 */
    @TableField(value = "comparison", typeHandler = PostgresTextTypeHandler.class)
    private String comparison;

    public String getComparison() { return comparison; }
    public void setComparison(String comparison) { this.comparison = comparison; }

    /** 是否通过检验 */
    @TableField("passed")
    private Boolean passed;

    /** 创建时间 */
    @TableField("created_at")
    private OffsetDateTime createdAt;

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }

    public UUID getBuildId() { return buildId; }
    public void setBuildId(UUID buildId) { this.buildId = buildId; }

    public UUID getActorId() { return actorId; }
    public void setActorId(UUID actorId) { this.actorId = actorId; }

    public String getQueryText() { return queryText; }
    public void setQueryText(String queryText) { this.queryText = queryText; }

    public Integer getExpectedOrdinal() { return expectedOrdinal; }
    public void setExpectedOrdinal(Integer expectedOrdinal) { this.expectedOrdinal = expectedOrdinal; }

    public String getMatches() { return matches; }
    public void setMatches(String matches) { this.matches = matches; }

    public Boolean getPassed() { return passed; }
    public void setPassed(Boolean passed) { this.passed = passed; }

    public OffsetDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(OffsetDateTime createdAt) { this.createdAt = createdAt; }
}
