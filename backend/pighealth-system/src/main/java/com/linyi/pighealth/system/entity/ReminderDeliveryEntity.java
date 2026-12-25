package com.linyi.pighealth.system.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.OffsetDateTime;
import java.util.UUID;

/** 外部提醒投递任务。仅用于持久层，不直接作为 API 响应。 */
@TableName(value = "reminder_delivery", autoResultMap = true)
public class ReminderDeliveryEntity {
    /** 主键ID */
    @TableId(value = "id", type = IdType.INPUT)
    private UUID id;

    /** 提醒订阅ID */
    @TableField("subscription_id")
    private UUID subscriptionId;

    /** 站内通知ID */
    @TableField("notification_id")
    private UUID notificationId;

    /** 外部提醒投递状态 */
    @TableField("state")
    private String state;

    /** 当前尝试次数 */
    @TableField("attempt")
    private Integer attempt;

    /** 累计重试次数 */
    @TableField("retries")
    private Integer retries;

    /** 下次执行时间 */
    @TableField("next_at")
    private OffsetDateTime nextAt;

    /** 任务租约截止时间 */
    @TableField("lease_until")
    private OffsetDateTime leaseUntil;

    /** 最近失败错误信息 */
    @TableField("last_error")
    private String lastError;

    /** 发送成功时间 */
    @TableField("sent_at")
    private OffsetDateTime sentAt;

    /** 创建时间 */
    @TableField("created_at")
    private OffsetDateTime createdAt;

    /** 投递重试窗口起点 */
    @TableField("window_start")
    private Integer windowStart;

    /** 最终失败时间 */
    @TableField("failed_at")
    private OffsetDateTime failedAt;

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }

    public UUID getSubscriptionId() { return subscriptionId; }
    public void setSubscriptionId(UUID subscriptionId) { this.subscriptionId = subscriptionId; }

    public UUID getNotificationId() { return notificationId; }
    public void setNotificationId(UUID notificationId) { this.notificationId = notificationId; }

    public String getState() { return state; }
    public void setState(String state) { this.state = state; }

    public Integer getAttempt() { return attempt; }
    public void setAttempt(Integer attempt) { this.attempt = attempt; }

    public Integer getRetries() { return retries; }
    public void setRetries(Integer retries) { this.retries = retries; }

    public OffsetDateTime getNextAt() { return nextAt; }
    public void setNextAt(OffsetDateTime nextAt) { this.nextAt = nextAt; }

    public OffsetDateTime getLeaseUntil() { return leaseUntil; }
    public void setLeaseUntil(OffsetDateTime leaseUntil) { this.leaseUntil = leaseUntil; }

    public String getLastError() { return lastError; }
    public void setLastError(String lastError) { this.lastError = lastError; }

    public OffsetDateTime getSentAt() { return sentAt; }
    public void setSentAt(OffsetDateTime sentAt) { this.sentAt = sentAt; }

    public OffsetDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(OffsetDateTime createdAt) { this.createdAt = createdAt; }

    public Integer getWindowStart() { return windowStart; }
    public void setWindowStart(Integer windowStart) { this.windowStart = windowStart; }

    public OffsetDateTime getFailedAt() { return failedAt; }
    public void setFailedAt(OffsetDateTime failedAt) { this.failedAt = failedAt; }
}
