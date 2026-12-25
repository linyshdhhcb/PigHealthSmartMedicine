package com.linyi.pighealth.system.entity;

import com.baomidou.mybatisplus.annotation.*;
import java.time.OffsetDateTime;
import java.util.UUID;

/** 邮箱目标验证码发送频率限制。仅用于持久层。 */
@TableName(value = "email_code_quota", autoResultMap = true)
public class EmailCodeQuotaEntity {
    /** 收件邮箱HMAC摘要 */
    @TableId(value = "target_digest", type = IdType.INPUT)
    private String targetDigest;

    /** 发送频率窗口起点 */
    @TableField("window_started_at")
    private OffsetDateTime windowStartedAt;

    /** 窗口内发送次数 */
    @TableField("sent_count")
    private Integer sentCount;

    /** 最近发送申请时间 */
    @TableField("last_sent_at")
    private OffsetDateTime lastSentAt;

    public String getTargetDigest() { return targetDigest; }
    public void setTargetDigest(String targetDigest) { this.targetDigest = targetDigest; }
    public OffsetDateTime getWindowStartedAt() { return windowStartedAt; }
    public void setWindowStartedAt(OffsetDateTime windowStartedAt) { this.windowStartedAt = windowStartedAt; }
    public Integer getSentCount() { return sentCount; }
    public void setSentCount(Integer sentCount) { this.sentCount = sentCount; }
    public OffsetDateTime getLastSentAt() { return lastSentAt; }
    public void setLastSentAt(OffsetDateTime lastSentAt) { this.lastSentAt = lastSentAt; }
}
