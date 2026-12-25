package com.linyi.pighealth.system.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.OffsetDateTime;
import java.util.UUID;

/** 猪场管理者交接。仅用于持久层，不直接作为 API 响应。 */
@TableName(value = "manager_handover", autoResultMap = true)
public class ManagerHandoverEntity {
    /** 主键ID */
    @TableId(value = "id", type = IdType.INPUT)
    private UUID id;

    /** 所属猪场ID */
    @TableField("farm_id")
    private UUID farmId;

    /** 原管理者账号ID */
    @TableField("outgoing")
    private UUID outgoing;

    /** 接任管理者账号ID */
    @TableField("incoming")
    private UUID incoming;

    /** 发起人账号ID */
    @TableField("initiated_by")
    private UUID initiatedBy;

    /** 业务操作原因 */
    @TableField("reason")
    private String reason;

    /** 管理交接状态 */
    @TableField("status")
    private String status;

    /** 有效截止时间 */
    @TableField("expires_at")
    private OffsetDateTime expiresAt;

    /** 乐观锁数据版本 */
    @TableField("row_version")
    private Long rowVersion;

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }

    public UUID getFarmId() { return farmId; }
    public void setFarmId(UUID farmId) { this.farmId = farmId; }

    public UUID getOutgoing() { return outgoing; }
    public void setOutgoing(UUID outgoing) { this.outgoing = outgoing; }

    public UUID getIncoming() { return incoming; }
    public void setIncoming(UUID incoming) { this.incoming = incoming; }

    public UUID getInitiatedBy() { return initiatedBy; }
    public void setInitiatedBy(UUID initiatedBy) { this.initiatedBy = initiatedBy; }

    public String getReason() { return reason; }
    public void setReason(String reason) { this.reason = reason; }

    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }

    public OffsetDateTime getExpiresAt() { return expiresAt; }
    public void setExpiresAt(OffsetDateTime expiresAt) { this.expiresAt = expiresAt; }

    public Long getRowVersion() { return rowVersion; }
    public void setRowVersion(Long rowVersion) { this.rowVersion = rowVersion; }
}
