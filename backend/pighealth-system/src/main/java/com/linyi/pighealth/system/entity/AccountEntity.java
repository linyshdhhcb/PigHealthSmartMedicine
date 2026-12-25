package com.linyi.pighealth.system.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.OffsetDateTime;
import java.util.UUID;

/** 系统账号。仅用于持久层，不直接作为 API 响应。 */
@TableName(value = "account", autoResultMap = true)
public class AccountEntity {
    /** 主键ID */
    @TableId(value = "id", type = IdType.INPUT)
    private UUID id;

    /** 规范化登录账号 */
    @TableField("login_norm")
    private String loginNorm;

    /** BCrypt 密码哈希 */
    @TableField("password_hash")
    private String passwordHash;

    /** 是否为平台管理员 */
    @TableField("admin")
    private Boolean admin;

    /** 是否启用 */
    @TableField("enabled")
    private Boolean enabled;

    /** 验证码摘要 */
    @TableField("challenge_digest")
    private String challengeDigest;

    /** 验证码有效截止时间 */
    @TableField("challenge_until")
    private OffsetDateTime challengeUntil;

    /** 乐观锁数据版本 */
    @TableField("row_version")
    private Long rowVersion;

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }

    public String getLoginNorm() { return loginNorm; }
    public void setLoginNorm(String loginNorm) { this.loginNorm = loginNorm; }

    public String getPasswordHash() { return passwordHash; }
    public void setPasswordHash(String passwordHash) { this.passwordHash = passwordHash; }

    public Boolean getAdmin() { return admin; }
    public void setAdmin(Boolean admin) { this.admin = admin; }

    public Boolean getEnabled() { return enabled; }
    public void setEnabled(Boolean enabled) { this.enabled = enabled; }

    public String getChallengeDigest() { return challengeDigest; }
    public void setChallengeDigest(String challengeDigest) { this.challengeDigest = challengeDigest; }

    public OffsetDateTime getChallengeUntil() { return challengeUntil; }
    public void setChallengeUntil(OffsetDateTime challengeUntil) { this.challengeUntil = challengeUntil; }

    public Long getRowVersion() { return rowVersion; }
    public void setRowVersion(Long rowVersion) { this.rowVersion = rowVersion; }
}
