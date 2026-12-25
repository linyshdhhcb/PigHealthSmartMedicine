package com.linyi.pighealth.system.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.OffsetDateTime;
import java.util.UUID;

/** 外部身份绑定。仅用于持久层，不直接作为 API 响应。 */
@TableName(value = "identity_binding", autoResultMap = true)
public class IdentityBindingEntity {
    /** 主键ID */
    @TableId(value = "id", type = IdType.INPUT)
    private UUID id;

    /** 账号ID */
    @TableField("account_id")
    private UUID accountId;

    /** 外部身份服务商 */
    @TableField("provider")
    private String provider;

    /** 客户端应用ID */
    @TableField("client_id")
    private String clientId;

    /** 外部身份主体摘要 */
    @TableField("subject_digest")
    private String subjectDigest;

    /** 创建时间 */
    @TableField("created_at")
    private OffsetDateTime createdAt;

    /** 撤销时间 */
    @TableField("revoked_at")
    private OffsetDateTime revokedAt;

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }

    public UUID getAccountId() { return accountId; }
    public void setAccountId(UUID accountId) { this.accountId = accountId; }

    public String getProvider() { return provider; }
    public void setProvider(String provider) { this.provider = provider; }

    public String getClientId() { return clientId; }
    public void setClientId(String clientId) { this.clientId = clientId; }

    public String getSubjectDigest() { return subjectDigest; }
    public void setSubjectDigest(String subjectDigest) { this.subjectDigest = subjectDigest; }

    public OffsetDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(OffsetDateTime createdAt) { this.createdAt = createdAt; }

    public OffsetDateTime getRevokedAt() { return revokedAt; }
    public void setRevokedAt(OffsetDateTime revokedAt) { this.revokedAt = revokedAt; }
}
