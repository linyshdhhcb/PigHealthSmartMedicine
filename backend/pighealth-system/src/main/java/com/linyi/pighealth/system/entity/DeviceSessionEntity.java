package com.linyi.pighealth.system.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.OffsetDateTime;
import java.util.UUID;

/** 账号设备会话。仅用于持久层，不直接作为 API 响应。 */
@TableName(value = "device_session", autoResultMap = true)
public class DeviceSessionEntity {
    /** 主键ID */
    @TableId(value = "id", type = IdType.INPUT)
    private UUID id;

    /** 账号ID */
    @TableField("account_id")
    private UUID accountId;

    /** 令牌摘要 */
    @TableField("token_digest")
    private String tokenDigest;

    /** 设备标识 */
    @TableField("device_key")
    private String deviceKey;

    /** 当前活动猪场ID */
    @TableField("active_space_id")
    private UUID activeSpaceId;

    /** 会话切场上下文版本 */
    @TableField("context_epoch")
    private Long contextEpoch;

    /** 有效截止时间 */
    @TableField("expires_at")
    private OffsetDateTime expiresAt;

    /** 撤销时间 */
    @TableField("revoked_at")
    private OffsetDateTime revokedAt;

    /** 客户端渠道 */
    @TableField("channel")
    private String channel;

    /** 关联外部身份绑定ID */
    @TableField("binding_id")
    private UUID bindingId;

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }

    public UUID getAccountId() { return accountId; }
    public void setAccountId(UUID accountId) { this.accountId = accountId; }

    public String getTokenDigest() { return tokenDigest; }
    public void setTokenDigest(String tokenDigest) { this.tokenDigest = tokenDigest; }

    public String getDeviceKey() { return deviceKey; }
    public void setDeviceKey(String deviceKey) { this.deviceKey = deviceKey; }

    public UUID getActiveSpaceId() { return activeSpaceId; }
    public void setActiveSpaceId(UUID activeSpaceId) { this.activeSpaceId = activeSpaceId; }

    public Long getContextEpoch() { return contextEpoch; }
    public void setContextEpoch(Long contextEpoch) { this.contextEpoch = contextEpoch; }

    public OffsetDateTime getExpiresAt() { return expiresAt; }
    public void setExpiresAt(OffsetDateTime expiresAt) { this.expiresAt = expiresAt; }

    public OffsetDateTime getRevokedAt() { return revokedAt; }
    public void setRevokedAt(OffsetDateTime revokedAt) { this.revokedAt = revokedAt; }

    public String getChannel() { return channel; }
    public void setChannel(String channel) { this.channel = channel; }

    public UUID getBindingId() { return bindingId; }
    public void setBindingId(UUID bindingId) { this.bindingId = bindingId; }
}
