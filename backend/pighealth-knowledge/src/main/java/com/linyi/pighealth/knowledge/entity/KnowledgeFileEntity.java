package com.linyi.pighealth.knowledge.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.OffsetDateTime;
import java.util.UUID;

/** 知识原始文件。仅用于持久层，不直接作为 API 响应。 */
@TableName(value = "knowledge_file", autoResultMap = true)
public class KnowledgeFileEntity {
    /** 主键ID */
    @TableId(value = "id", type = IdType.INPUT)
    private UUID id;

    /** 所属猪场ID */
    @TableField("farm_id")
    private UUID farmId;

    /** 知识文件上传人账号ID */
    @TableField("owner_id")
    private UUID ownerId;

    /** 数据范围标识 */
    @TableField("scope_key")
    private String scopeKey;

    /** 内容或请求摘要 */
    @TableField("digest")
    private String digest;

    /** 文件大小（字节） */
    @TableField("size_bytes")
    private Integer sizeBytes;

    /** 文件扩展名 */
    @TableField("extension")
    private String extension;

    /** 创建时间 */
    @TableField("created_at")
    private OffsetDateTime createdAt;

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }

    public UUID getFarmId() { return farmId; }
    public void setFarmId(UUID farmId) { this.farmId = farmId; }

    public UUID getOwnerId() { return ownerId; }
    public void setOwnerId(UUID ownerId) { this.ownerId = ownerId; }

    public String getScopeKey() { return scopeKey; }
    public void setScopeKey(String scopeKey) { this.scopeKey = scopeKey; }

    public String getDigest() { return digest; }
    public void setDigest(String digest) { this.digest = digest; }

    public Integer getSizeBytes() { return sizeBytes; }
    public void setSizeBytes(Integer sizeBytes) { this.sizeBytes = sizeBytes; }

    public String getExtension() { return extension; }
    public void setExtension(String extension) { this.extension = extension; }

    public OffsetDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(OffsetDateTime createdAt) { this.createdAt = createdAt; }
}
