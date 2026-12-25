package com.linyi.pighealth.system.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.OffsetDateTime;
import java.util.UUID;

/** 幂等操作回执。仅用于持久层，不直接作为 API 响应。 复合主键：使用显式 Mapper XML，不使用通用单主键 CRUD。 */
@TableName(value = "command_receipt", autoResultMap = true)
public class CommandReceiptEntity {
    /** 操作者账号ID */
    @TableField("actor")
    private UUID actor;

    /** 客户端幂等请求键 */
    @TableField("key")
    private UUID key;

    /** 请求内容指纹 */
    @TableField("digest")
    private String digest;

    /** 操作返回的对象ID */
    @TableField("subject")
    private UUID subject;

    /** 创建时间 */
    @TableField("created_at")
    private OffsetDateTime createdAt;

    /** 所属猪场ID */
    @TableField("farm_id")
    private UUID farmId;

    public UUID getActor() { return actor; }
    public void setActor(UUID actor) { this.actor = actor; }

    public UUID getKey() { return key; }
    public void setKey(UUID key) { this.key = key; }

    public String getDigest() { return digest; }
    public void setDigest(String digest) { this.digest = digest; }

    public UUID getSubject() { return subject; }
    public void setSubject(UUID subject) { this.subject = subject; }

    public OffsetDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(OffsetDateTime createdAt) { this.createdAt = createdAt; }

    public UUID getFarmId() { return farmId; }
    public void setFarmId(UUID farmId) { this.farmId = farmId; }
}
