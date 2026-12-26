package com.linyi.pighealth.knowledge.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.OffsetDateTime;
import java.util.UUID;

/** 文档专业复核指派。仅用于持久层，不直接作为 API 响应。 */
@TableName(value = "review_assignment", autoResultMap = true)
public class ReviewAssignmentEntity {
    /** 主键ID */
    @TableId(value = "id", type = IdType.INPUT)
    private UUID id;

    /** 所属猪场ID */
    @TableField("farm_id")
    private UUID farmId;

    /** 数据范围标识 */
    @TableField("scope_key")
    private String scopeKey;

    /** 文档版本ID */
    @TableField("revision_id")
    private UUID revisionId;

    /** 复核人账号ID */
    @TableField("reviewer_id")
    private UUID reviewerId;

    /** 原授权记录ID */
    @TableField("grant_id")
    private UUID grantId;

    /** 指派人账号ID */
    @TableField("assigned_by")
    private UUID assignedBy;

    /** 复核授权截止时间 */
    @TableField("expires_at")
    private OffsetDateTime expiresAt;

    /** 过期文档续审拟定的有效期末日 */
    @TableField("renewal_until")
    private java.time.LocalDate renewalUntil;

    public java.time.LocalDate getRenewalUntil() { return renewalUntil; }
    public void setRenewalUntil(java.time.LocalDate renewalUntil) { this.renewalUntil = renewalUntil; }

    /** 撤销时间 */
    @TableField("revoked_at")
    private OffsetDateTime revokedAt;

    /** 指派时间 */
    @TableField("assigned_at")
    private OffsetDateTime assignedAt;

    /** 复核资料适用对象 */
    @TableField("audience")
    private String audience;

    /** 报告内容摘要 */
    @TableField("report_digest")
    private String reportDigest;

    /** 解析产物清单摘要 */
    @TableField("manifest_digest")
    private String manifestDigest;

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }

    public UUID getFarmId() { return farmId; }
    public void setFarmId(UUID farmId) { this.farmId = farmId; }

    public String getScopeKey() { return scopeKey; }
    public void setScopeKey(String scopeKey) { this.scopeKey = scopeKey; }

    public UUID getRevisionId() { return revisionId; }
    public void setRevisionId(UUID revisionId) { this.revisionId = revisionId; }

    public UUID getReviewerId() { return reviewerId; }
    public void setReviewerId(UUID reviewerId) { this.reviewerId = reviewerId; }

    public UUID getGrantId() { return grantId; }
    public void setGrantId(UUID grantId) { this.grantId = grantId; }

    public UUID getAssignedBy() { return assignedBy; }
    public void setAssignedBy(UUID assignedBy) { this.assignedBy = assignedBy; }

    public OffsetDateTime getExpiresAt() { return expiresAt; }
    public void setExpiresAt(OffsetDateTime expiresAt) { this.expiresAt = expiresAt; }

    public OffsetDateTime getRevokedAt() { return revokedAt; }
    public void setRevokedAt(OffsetDateTime revokedAt) { this.revokedAt = revokedAt; }

    public OffsetDateTime getAssignedAt() { return assignedAt; }
    public void setAssignedAt(OffsetDateTime assignedAt) { this.assignedAt = assignedAt; }

    public String getAudience() { return audience; }
    public void setAudience(String audience) { this.audience = audience; }

    public String getReportDigest() { return reportDigest; }
    public void setReportDigest(String reportDigest) { this.reportDigest = reportDigest; }

    public String getManifestDigest() { return manifestDigest; }
    public void setManifestDigest(String manifestDigest) { this.manifestDigest = manifestDigest; }
}
