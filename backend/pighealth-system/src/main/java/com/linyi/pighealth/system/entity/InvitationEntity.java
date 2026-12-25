package com.linyi.pighealth.system.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.linyi.pighealth.common.persistence.PostgresTextTypeHandler;
import java.time.OffsetDateTime;
import java.util.UUID;

/** 成员入场邀请。仅用于持久层，不直接作为 API 响应。 */
@TableName(value = "invitation", autoResultMap = true)
public class InvitationEntity {
    /** 主键ID */
    @TableId(value = "id", type = IdType.INPUT)
    private UUID id;

    /** 所属猪场ID */
    @TableField("farm_id")
    private UUID farmId;

    /** 受邀账号ID */
    @TableField("target")
    private UUID target;

    /** 发出邀请的账号ID */
    @TableField("issued_by")
    private UUID issuedBy;

    /** 角色与责任区授权明细 */
    @TableField(value = "bindings", typeHandler = PostgresTextTypeHandler.class)
    private String bindings;

    /** 令牌摘要 */
    @TableField("token_digest")
    private String tokenDigest;

    /** 有效截止时间 */
    @TableField("expires_at")
    private OffsetDateTime expiresAt;

    /** 业务状态 */
    @TableField("status")
    private String status;

    /** 成员授权有效期 */
    @TableField("valid_to")
    private OffsetDateTime validTo;

    /** 邀请时兽医任职核验时间 */
    @TableField("vet_verified_at")
    private OffsetDateTime vetVerifiedAt;

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }

    public UUID getFarmId() { return farmId; }
    public void setFarmId(UUID farmId) { this.farmId = farmId; }

    public UUID getTarget() { return target; }
    public void setTarget(UUID target) { this.target = target; }

    public UUID getIssuedBy() { return issuedBy; }
    public void setIssuedBy(UUID issuedBy) { this.issuedBy = issuedBy; }

    public String getBindings() { return bindings; }
    public void setBindings(String bindings) { this.bindings = bindings; }

    public String getTokenDigest() { return tokenDigest; }
    public void setTokenDigest(String tokenDigest) { this.tokenDigest = tokenDigest; }

    public OffsetDateTime getExpiresAt() { return expiresAt; }
    public void setExpiresAt(OffsetDateTime expiresAt) { this.expiresAt = expiresAt; }

    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }

    public OffsetDateTime getValidTo() { return validTo; }
    public void setValidTo(OffsetDateTime validTo) { this.validTo = validTo; }

    public OffsetDateTime getVetVerifiedAt() { return vetVerifiedAt; }
    public void setVetVerifiedAt(OffsetDateTime vetVerifiedAt) { this.vetVerifiedAt = vetVerifiedAt; }
}
