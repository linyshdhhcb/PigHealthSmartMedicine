package com.linyi.pighealth.clinical.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.OffsetDateTime;
import java.util.UUID;

/** 防疫责任兽医交接。仅用于持久层，不直接作为 API 响应。 */
@TableName(value = "prevention_handover", autoResultMap = true)
public class PreventionHandoverEntity {
    /** 主键ID */
    @TableId(value = "id", type = IdType.INPUT)
    private UUID id;

    /** 所属猪场ID */
    @TableField("farm_id")
    private UUID farmId;

    /** 计划ID */
    @TableField("plan_id")
    private UUID planId;

    /** 原责任兽医账号ID */
    @TableField("previous_vet")
    private UUID previousVet;

    /** 接任兽医账号ID */
    @TableField("next_vet")
    private UUID nextVet;

    /** 管理者账号ID */
    @TableField("manager")
    private UUID manager;

    /** 业务操作原因 */
    @TableField("reason")
    private String reason;

    /** 计划数据版本 */
    @TableField("plan_version")
    private Long planVersion;

    /** 变更时间 */
    @TableField("changed_at")
    private OffsetDateTime changedAt;

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }

    public UUID getFarmId() { return farmId; }
    public void setFarmId(UUID farmId) { this.farmId = farmId; }

    public UUID getPlanId() { return planId; }
    public void setPlanId(UUID planId) { this.planId = planId; }

    public UUID getPreviousVet() { return previousVet; }
    public void setPreviousVet(UUID previousVet) { this.previousVet = previousVet; }

    public UUID getNextVet() { return nextVet; }
    public void setNextVet(UUID nextVet) { this.nextVet = nextVet; }

    public UUID getManager() { return manager; }
    public void setManager(UUID manager) { this.manager = manager; }

    public String getReason() { return reason; }
    public void setReason(String reason) { this.reason = reason; }

    public Long getPlanVersion() { return planVersion; }
    public void setPlanVersion(Long planVersion) { this.planVersion = planVersion; }

    public OffsetDateTime getChangedAt() { return changedAt; }
    public void setChangedAt(OffsetDateTime changedAt) { this.changedAt = changedAt; }
}
