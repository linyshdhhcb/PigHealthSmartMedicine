package com.linyi.pighealth.health.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import java.util.UUID;

/** 现场提交幂等回执。仅用于持久层，不直接作为 API 响应。 复合主键：使用显式 Mapper XML，不使用通用单主键 CRUD。 */
@TableName(value = "health_submission", autoResultMap = true)
public class HealthSubmissionEntity {
    /** 所属猪场ID */
    @TableField("farm_id")
    private UUID farmId;

    /** 操作者账号ID */
    @TableField("actor")
    private UUID actor;

    /** 客户端事件编号 */
    @TableField("client_event_id")
    private UUID clientEventId;

    /** 现场提交请求摘要 */
    @TableField("digest")
    private String digest;

    /** 现场提交生成对象ID */
    @TableField("subject")
    private UUID subject;

    public UUID getFarmId() { return farmId; }
    public void setFarmId(UUID farmId) { this.farmId = farmId; }

    public UUID getActor() { return actor; }
    public void setActor(UUID actor) { this.actor = actor; }

    public UUID getClientEventId() { return clientEventId; }
    public void setClientEventId(UUID clientEventId) { this.clientEventId = clientEventId; }

    public String getDigest() { return digest; }
    public void setDigest(String digest) { this.digest = digest; }

    public UUID getSubject() { return subject; }
    public void setSubject(UUID subject) { this.subject = subject; }
}
