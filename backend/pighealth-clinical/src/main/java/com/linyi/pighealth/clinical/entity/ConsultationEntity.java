package com.linyi.pighealth.clinical.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.OffsetDateTime;
import java.util.UUID;

/** 病例会诊邀请。仅用于持久层，不直接作为 API 响应。 */
@TableName(value = "consultation", autoResultMap = true)
public class ConsultationEntity {
    /** 主键ID */
    @TableId(value = "id", type = IdType.INPUT)
    private UUID id;

    /** 所属猪场ID */
    @TableField("farm_id")
    private UUID farmId;

    /** 病例ID */
    @TableField("case_id")
    private UUID caseId;

    /** 受邀会诊兽医账号ID */
    @TableField("invited_vet_id")
    private UUID invitedVetId;

    /** 会诊目的 */
    @TableField("purpose")
    private String purpose;

    /** 有效截止时间 */
    @TableField("expires_at")
    private OffsetDateTime expiresAt;

    /** 撤销时间 */
    @TableField("revoked_at")
    private OffsetDateTime revokedAt;

    /** 创建时间 */
    @TableField("created_at")
    private OffsetDateTime createdAt;

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }

    public UUID getFarmId() { return farmId; }
    public void setFarmId(UUID farmId) { this.farmId = farmId; }

    public UUID getCaseId() { return caseId; }
    public void setCaseId(UUID caseId) { this.caseId = caseId; }

    public UUID getInvitedVetId() { return invitedVetId; }
    public void setInvitedVetId(UUID invitedVetId) { this.invitedVetId = invitedVetId; }

    public String getPurpose() { return purpose; }
    public void setPurpose(String purpose) { this.purpose = purpose; }

    public OffsetDateTime getExpiresAt() { return expiresAt; }
    public void setExpiresAt(OffsetDateTime expiresAt) { this.expiresAt = expiresAt; }

    public OffsetDateTime getRevokedAt() { return revokedAt; }
    public void setRevokedAt(OffsetDateTime revokedAt) { this.revokedAt = revokedAt; }

    public OffsetDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(OffsetDateTime createdAt) { this.createdAt = createdAt; }
}
