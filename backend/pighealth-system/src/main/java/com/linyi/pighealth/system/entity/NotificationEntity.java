package com.linyi.pighealth.system.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.OffsetDateTime;
import java.util.UUID;

/** 站内消息通知。仅用于持久层，不直接作为 API 响应。 */
@TableName(value = "notification", autoResultMap = true)
public class NotificationEntity {
    /** 主键ID */
    @TableId(value = "id", type = IdType.INPUT)
    private UUID id;

    /** 待办事项ID */
    @TableField("work_id")
    private UUID workId;

    /** 通知接收人账号ID */
    @TableField("recipient")
    private UUID recipient;

    /** 通知事件类型 */
    @TableField("event")
    private String event;

    /** 通知生成轮次 */
    @TableField("round_no")
    private Integer roundNo;

    /** 创建时间 */
    @TableField("created_at")
    private OffsetDateTime createdAt;

    /** 消息读取时间 */
    @TableField("read_at")
    private OffsetDateTime readAt;

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }

    public UUID getWorkId() { return workId; }
    public void setWorkId(UUID workId) { this.workId = workId; }

    public UUID getRecipient() { return recipient; }
    public void setRecipient(UUID recipient) { this.recipient = recipient; }

    public String getEvent() { return event; }
    public void setEvent(String event) { this.event = event; }

    public Integer getRoundNo() { return roundNo; }
    public void setRoundNo(Integer roundNo) { this.roundNo = roundNo; }

    public OffsetDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(OffsetDateTime createdAt) { this.createdAt = createdAt; }

    public OffsetDateTime getReadAt() { return readAt; }
    public void setReadAt(OffsetDateTime readAt) { this.readAt = readAt; }
}
