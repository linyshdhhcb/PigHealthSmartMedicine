package com.linyi.pighealth.system.entity;

import com.baomidou.mybatisplus.annotation.*;
import java.time.OffsetDateTime;
import java.util.UUID;

/** 普通工作交接与接收回执。 */
@TableName(value = "work_transfer", autoResultMap = true)
public class WorkTransferEntity {
    /** 记录编号 */
    @TableId(value = "id", type = IdType.INPUT)
    private UUID id;
    /** 所属猪场 */
    @TableField("farm_id")
    private UUID farmId;
    /** 原工作项 */
    @TableField("work_id")
    private UUID workId;
    /** 发起时版本 */
    @TableField("work_version")
    private Long workVersion;
    /** 发起管理者 */
    @TableField("manager")
    private UUID manager;
    /** 原负责人 */
    @TableField("previous_owner")
    private UUID previousOwner;
    /** 拟接收人 */
    @TableField("recipient")
    private UUID recipient;
    /** 交接原因 */
    @TableField("reason")
    private String reason;
    /** 接收状态 */
    @TableField("status")
    private String status;
    /** 发起时间 */
    @TableField("created_at")
    private OffsetDateTime createdAt;
    /** 确认截止时间 */
    @TableField("expires_at")
    private OffsetDateTime expiresAt;
    /** 处理时间 */
    @TableField("closed_at")
    private OffsetDateTime closedAt;
}
