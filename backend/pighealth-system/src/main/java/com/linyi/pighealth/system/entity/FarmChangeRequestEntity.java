package com.linyi.pighealth.system.entity;

import com.baomidou.mybatisplus.annotation.*;
import java.time.OffsetDateTime;
import java.util.UUID;

/** 猪场启停申请与平台回执。 */
@TableName(value = "farm_change_request", autoResultMap = true)
public class FarmChangeRequestEntity {
    /** 记录编号 */
    @TableId(value = "id", type = IdType.INPUT)
    private UUID id;
    /** 所属猪场 */
    @TableField("farm_id")
    private UUID farmId;
    /** 申请时猪场版本 */
    @TableField("farm_version")
    private Long farmVersion;
    /** 原申请人 */
    @TableField("requester")
    private UUID requester;
    /** 冻结或恢复 */
    @TableField("action")
    private String action;
    /** 平台处理人 */
    @TableField("reviewer")
    private UUID reviewer;
    /** 申请原因 */
    @TableField("reason")
    private String reason;
    /** 平台答复 */
    @TableField("reply")
    private String reply;
    /** 处理状态 */
    @TableField("status")
    private String status;
    /** 申请时间 */
    @TableField("created_at")
    private OffsetDateTime createdAt;
    /** 受理时间 */
    @TableField("closed_at")
    private OffsetDateTime closedAt;
}
