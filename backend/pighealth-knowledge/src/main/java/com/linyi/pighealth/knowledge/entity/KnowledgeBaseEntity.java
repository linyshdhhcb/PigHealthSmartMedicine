package com.linyi.pighealth.knowledge.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.OffsetDateTime;
import java.util.UUID;

/** 知识库。仅用于持久层，不直接作为 API 响应。 */
@TableName(value = "knowledge_base", autoResultMap = true)
public class KnowledgeBaseEntity {
    /** 主键ID */
    @TableId(value = "id", type = IdType.INPUT)
    private UUID id;

    /** 所属猪场ID */
    @TableField("farm_id")
    private UUID farmId;

    /** 数据范围标识 */
    @TableField("scope_key")
    private String scopeKey;

    /** 知识库编码 */
    @TableField("code")
    private String code;

    /** 业务标题 */
    @TableField("title")
    private String title;

    /** 资料适用对象范围 */
    @TableField("audience")
    private String audience;

    /** 创建人账号ID */
    @TableField("created_by")
    private UUID createdBy;

    /** 创建时间 */
    @TableField("created_at")
    private OffsetDateTime createdAt;

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }

    public UUID getFarmId() { return farmId; }
    public void setFarmId(UUID farmId) { this.farmId = farmId; }

    public String getScopeKey() { return scopeKey; }
    public void setScopeKey(String scopeKey) { this.scopeKey = scopeKey; }

    public String getCode() { return code; }
    public void setCode(String code) { this.code = code; }

    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }

    public String getAudience() { return audience; }
    public void setAudience(String audience) { this.audience = audience; }

    public UUID getCreatedBy() { return createdBy; }
    public void setCreatedBy(UUID createdBy) { this.createdBy = createdBy; }

    public OffsetDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(OffsetDateTime createdAt) { this.createdAt = createdAt; }
}
