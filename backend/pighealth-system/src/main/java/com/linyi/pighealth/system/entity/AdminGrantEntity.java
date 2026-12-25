package com.linyi.pighealth.system.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.OffsetDateTime;
import java.util.UUID;

/** 平台管理员授权记录。仅用于持久层，不直接作为 API 响应。 */
@TableName(value = "admin_grant", autoResultMap = true)
public class AdminGrantEntity {
    /** 主键ID */
    @TableId(value = "id", type = IdType.INPUT)
    private UUID id;

    /** 被授予管理员权限的账号ID */
    @TableField("account_id")
    private UUID accountId;

    /** 授权人账号ID */
    @TableField("granted_by")
    private UUID grantedBy;

    /** 授权时间 */
    @TableField("granted_at")
    private OffsetDateTime grantedAt;

    /** 撤销时间 */
    @TableField("revoked_at")
    private OffsetDateTime revokedAt;

    /** 撤销人账号ID */
    @TableField("revoked_by")
    private UUID revokedBy;

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }

    public UUID getAccountId() { return accountId; }
    public void setAccountId(UUID accountId) { this.accountId = accountId; }

    public UUID getGrantedBy() { return grantedBy; }
    public void setGrantedBy(UUID grantedBy) { this.grantedBy = grantedBy; }

    public OffsetDateTime getGrantedAt() { return grantedAt; }
    public void setGrantedAt(OffsetDateTime grantedAt) { this.grantedAt = grantedAt; }

    public OffsetDateTime getRevokedAt() { return revokedAt; }
    public void setRevokedAt(OffsetDateTime revokedAt) { this.revokedAt = revokedAt; }

    public UUID getRevokedBy() { return revokedBy; }
    public void setRevokedBy(UUID revokedBy) { this.revokedBy = revokedBy; }
}
