package com.linyi.pighealth.system.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.linyi.pighealth.common.persistence.PostgresTextTypeHandler;
import java.util.UUID;

/** 审计变更快照。仅用于持久层，不直接作为 API 响应。 */
@TableName(value = "audit_change", autoResultMap = true)
public class AuditChangeEntity {
    /** 审计顺序号 */
    @TableId(value = "seq", type = IdType.INPUT)
    private Long seq;

    /** 请求追踪ID */
    @TableField("request_id")
    private UUID requestId;

    /** 所属猪场ID */
    @TableField("farm_id")
    private UUID farmId;

    /** 发生变更的实体名称 */
    @TableField("entity")
    private String entity;

    /** 变更前审计快照 */
    @TableField(value = "before_state", typeHandler = PostgresTextTypeHandler.class)
    private String beforeState;

    /** 变更后审计快照 */
    @TableField(value = "after_state", typeHandler = PostgresTextTypeHandler.class)
    private String afterState;

    public Long getSeq() { return seq; }
    public void setSeq(Long seq) { this.seq = seq; }

    public UUID getRequestId() { return requestId; }
    public void setRequestId(UUID requestId) { this.requestId = requestId; }

    public UUID getFarmId() { return farmId; }
    public void setFarmId(UUID farmId) { this.farmId = farmId; }

    public String getEntity() { return entity; }
    public void setEntity(String entity) { this.entity = entity; }

    public String getBeforeState() { return beforeState; }
    public void setBeforeState(String beforeState) { this.beforeState = beforeState; }

    public String getAfterState() { return afterState; }
    public void setAfterState(String afterState) { this.afterState = afterState; }
}
