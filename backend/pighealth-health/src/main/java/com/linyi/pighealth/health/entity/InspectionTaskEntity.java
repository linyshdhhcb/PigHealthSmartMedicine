package com.linyi.pighealth.health.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.OffsetDateTime;
import java.util.UUID;

/** 巡检派发任务。仅用于持久层，不直接作为 API 响应。 */
@TableName(value = "inspection_task", autoResultMap = true)
public class InspectionTaskEntity {
    /** 主键ID */
    @TableId(value = "id", type = IdType.INPUT)
    private UUID id;

    /** 所属猪场ID */
    @TableField("farm_id")
    private UUID farmId;

    /** 巡检计划ID */
    @TableField("plan_id")
    private UUID planId;

    /** 巡检派单时段开始时间 */
    @TableField("slot_start")
    private OffsetDateTime slotStart;

    /** 批次栏位存栏版本 */
    @TableField("location_version")
    private Long locationVersion;

    /** 巡检任务状态 */
    @TableField("status")
    private String status;

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }

    public UUID getFarmId() { return farmId; }
    public void setFarmId(UUID farmId) { this.farmId = farmId; }

    public UUID getPlanId() { return planId; }
    public void setPlanId(UUID planId) { this.planId = planId; }

    public OffsetDateTime getSlotStart() { return slotStart; }
    public void setSlotStart(OffsetDateTime slotStart) { this.slotStart = slotStart; }

    public Long getLocationVersion() { return locationVersion; }
    public void setLocationVersion(Long locationVersion) { this.locationVersion = locationVersion; }

    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
}
