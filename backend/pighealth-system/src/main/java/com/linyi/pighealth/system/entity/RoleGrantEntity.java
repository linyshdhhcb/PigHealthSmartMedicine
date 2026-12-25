package com.linyi.pighealth.system.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.OffsetDateTime;
import java.util.UUID;

/** 猪场角色与范围授权。仅用于持久层，不直接作为 API 响应。 */
@TableName(value = "role_grant", autoResultMap = true)
public class RoleGrantEntity {
    /** 主键ID */
    @TableId(value = "id", type = IdType.INPUT)
    private UUID id;

    /** 所属猪场ID */
    @TableField("farm_id")
    private UUID farmId;

    /** 猪场成员ID */
    @TableField("membership_id")
    private UUID membershipId;

    /** 猪场业务角色 */
    @TableField("role")
    private String role;

    /** 所属猪舍ID */
    @TableField("house_id")
    private UUID houseId;

    /** 所在猪栏ID */
    @TableField("pen_id")
    private UUID penId;

    /** 授权人账号ID */
    @TableField("granted_by")
    private UUID grantedBy;

    /** 授权时间 */
    @TableField("granted_at")
    private OffsetDateTime grantedAt;

    /** 撤销时间 */
    @TableField("revoked_at")
    private OffsetDateTime revokedAt;

    /** 授权有效截止时间 */
    @TableField("valid_to")
    private OffsetDateTime validTo;

    /** 兽医任职核验时间 */
    @TableField("vet_verified_at")
    private OffsetDateTime vetVerifiedAt;

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }

    public UUID getFarmId() { return farmId; }
    public void setFarmId(UUID farmId) { this.farmId = farmId; }

    public UUID getMembershipId() { return membershipId; }
    public void setMembershipId(UUID membershipId) { this.membershipId = membershipId; }

    public String getRole() { return role; }
    public void setRole(String role) { this.role = role; }

    public UUID getHouseId() { return houseId; }
    public void setHouseId(UUID houseId) { this.houseId = houseId; }

    public UUID getPenId() { return penId; }
    public void setPenId(UUID penId) { this.penId = penId; }

    public UUID getGrantedBy() { return grantedBy; }
    public void setGrantedBy(UUID grantedBy) { this.grantedBy = grantedBy; }

    public OffsetDateTime getGrantedAt() { return grantedAt; }
    public void setGrantedAt(OffsetDateTime grantedAt) { this.grantedAt = grantedAt; }

    public OffsetDateTime getRevokedAt() { return revokedAt; }
    public void setRevokedAt(OffsetDateTime revokedAt) { this.revokedAt = revokedAt; }

    public OffsetDateTime getValidTo() { return validTo; }
    public void setValidTo(OffsetDateTime validTo) { this.validTo = validTo; }

    public OffsetDateTime getVetVerifiedAt() { return vetVerifiedAt; }
    public void setVetVerifiedAt(OffsetDateTime vetVerifiedAt) { this.vetVerifiedAt = vetVerifiedAt; }
}
