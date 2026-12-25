package com.linyi.pighealth.system.entity;

import com.baomidou.mybatisplus.annotation.*;
import java.time.OffsetDateTime;
import java.util.UUID;

/** 用户邮箱验证码及账号频率限制。仅用于持久层。 */
@TableName(value = "user_email_challenge", autoResultMap = true)
public class UserEmailChallengeEntity {
    /** 申请人账号 */
    @TableId(value = "account_id", type = IdType.INPUT)
    private UUID accountId;

    /** 申请设备会话 */
    @TableField("session_id")
    private UUID sessionId;

    /** 待验证邮箱 */
    @TableField("target_email")
    private String targetEmail;

    /** 验证码HMAC摘要 */
    @TableField("code_digest")
    private String codeDigest;

    /** 验证码截止时间 */
    @TableField("expires_at")
    private OffsetDateTime expiresAt;

    /** 本次校验失败次数 */
    @TableField("attempts")
    private Integer attempts;

    /** 发送频率窗口起点 */
    @TableField("window_started_at")
    private OffsetDateTime windowStartedAt;

    /** 窗口内发送次数 */
    @TableField("sent_count")
    private Integer sentCount;

    /** 最近发送申请时间 */
    @TableField("last_sent_at")
    private OffsetDateTime lastSentAt;

    public UUID getAccountId() { return accountId; }
    public void setAccountId(UUID accountId) { this.accountId = accountId; }
    public UUID getSessionId() { return sessionId; }
    public void setSessionId(UUID sessionId) { this.sessionId = sessionId; }
    public String getTargetEmail() { return targetEmail; }
    public void setTargetEmail(String targetEmail) { this.targetEmail = targetEmail; }
    public String getCodeDigest() { return codeDigest; }
    public void setCodeDigest(String codeDigest) { this.codeDigest = codeDigest; }
    public OffsetDateTime getExpiresAt() { return expiresAt; }
    public void setExpiresAt(OffsetDateTime expiresAt) { this.expiresAt = expiresAt; }
    public Integer getAttempts() { return attempts; }
    public void setAttempts(Integer attempts) { this.attempts = attempts; }
    public OffsetDateTime getWindowStartedAt() { return windowStartedAt; }
    public void setWindowStartedAt(OffsetDateTime windowStartedAt) { this.windowStartedAt = windowStartedAt; }
    public Integer getSentCount() { return sentCount; }
    public void setSentCount(Integer sentCount) { this.sentCount = sentCount; }
    public OffsetDateTime getLastSentAt() { return lastSentAt; }
    public void setLastSentAt(OffsetDateTime lastSentAt) { this.lastSentAt = lastSentAt; }
}
