package com.linyi.pighealth.knowledge.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.util.UUID;

/** 知识来源档案。仅用于持久层，不直接作为 API 响应。 */
@TableName(value = "knowledge_source", autoResultMap = true)
public class KnowledgeSourceEntity {
    /** 主键ID */
    @TableId(value = "id", type = IdType.INPUT)
    private UUID id;

    /** 所属猪场ID */
    @TableField("farm_id")
    private UUID farmId;

    /** 数据范围标识 */
    @TableField("scope_key")
    private String scopeKey;

    /** 所属知识库ID */
    @TableField("base_id")
    private UUID baseId;

    /** 知识来源标识 */
    @TableField("source_key")
    private String sourceKey;

    /** 知识可见范围版本 */
    @TableField("visibility_epoch")
    private Long visibilityEpoch;

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }

    public UUID getFarmId() { return farmId; }
    public void setFarmId(UUID farmId) { this.farmId = farmId; }

    public String getScopeKey() { return scopeKey; }
    public void setScopeKey(String scopeKey) { this.scopeKey = scopeKey; }

    public UUID getBaseId() { return baseId; }
    public void setBaseId(UUID baseId) { this.baseId = baseId; }

    public String getSourceKey() { return sourceKey; }
    public void setSourceKey(String sourceKey) { this.sourceKey = sourceKey; }

    public Long getVisibilityEpoch() { return visibilityEpoch; }
    public void setVisibilityEpoch(Long visibilityEpoch) { this.visibilityEpoch = visibilityEpoch; }
}
