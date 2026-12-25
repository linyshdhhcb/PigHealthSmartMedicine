package com.linyi.pighealth.system.entity;

import com.baomidou.mybatisplus.annotation.*;
import java.time.OffsetDateTime;
import java.util.UUID;

/** 用户个人资料。仅用于持久层。 */
@TableName(value = "user_profile", autoResultMap = true)
public class UserProfileEntity {
    /** 账号主键 */
    @TableId(value = "account_id", type = IdType.INPUT)
    private UUID accountId;

    /** 用户昵称 */
    @TableField("display_name")
    private String displayName;

    /** 真实姓名 */
    @TableField("real_name")
    private String realName;

    /** 联系电话 */
    @TableField("phone")
    private String phone;

    /** 联系邮箱 */
    @TableField("email")
    private String email;

    /** 邮箱核验时间 */
    @TableField("email_verified_at")
    private OffsetDateTime emailVerifiedAt;

    /** 个人简介 */
    @TableField("bio")
    private String bio;

    /** 规范化头像PNG */
    @TableField("avatar_png")
    private byte[] avatarPng;

    /** 资料乐观锁版本 */
    @TableField("row_version")
    private Long rowVersion;

    /** 最近修改时间 */
    @TableField("updated_at")
    private OffsetDateTime updatedAt;

    public UUID getAccountId() { return accountId; }
    public void setAccountId(UUID accountId) { this.accountId = accountId; }
    public String getDisplayName() { return displayName; }
    public void setDisplayName(String displayName) { this.displayName = displayName; }
    public String getRealName() { return realName; }
    public void setRealName(String realName) { this.realName = realName; }
    public String getPhone() { return phone; }
    public void setPhone(String phone) { this.phone = phone; }
    public String getEmail() { return email; }
    public void setEmail(String email) { this.email = email; }
    public OffsetDateTime getEmailVerifiedAt() { return emailVerifiedAt; }
    public void setEmailVerifiedAt(OffsetDateTime emailVerifiedAt) { this.emailVerifiedAt = emailVerifiedAt; }
    public String getBio() { return bio; }
    public void setBio(String bio) { this.bio = bio; }
    public byte[] getAvatarPng() { return avatarPng; }
    public void setAvatarPng(byte[] avatarPng) { this.avatarPng = avatarPng; }
    public Long getRowVersion() { return rowVersion; }
    public void setRowVersion(Long rowVersion) { this.rowVersion = rowVersion; }
    public OffsetDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(OffsetDateTime updatedAt) { this.updatedAt = updatedAt; }
}
