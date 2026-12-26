package com.linyi.pighealth.farm.entity;

import com.baomidou.mybatisplus.annotation.*;
import java.time.*;
import java.util.UUID;

@TableName(value = "health_signal", autoResultMap = true)
public class HealthSignalEntity {
    /** 预警编号 */
    @TableId(value = "id", type = IdType.INPUT)
    private UUID id;
    /** 关联病例编号 */
    @TableField("case_id")
    private UUID caseId;
    public UUID getCaseId() { return caseId; }
    public void setCaseId(UUID value) { this.caseId = value; }
    public UUID getId() { return id; }
    public void setId(UUID value) { this.id = value; }

    /** 猪场编号 */
    @TableField("farm_id")
    private UUID farmId;
    public UUID getFarmId() { return farmId; }
    public void setFarmId(UUID value) { this.farmId = value; }

    /** 猪场当地日期 */
    @TableField("day")
    private LocalDate day;
    public LocalDate getDay() { return day; }
    public void setDay(LocalDate value) { this.day = value; }

    /** 猪舍编号 */
    @TableField("house_id")
    private UUID houseId;
    public UUID getHouseId() { return houseId; }
    public void setHouseId(UUID value) { this.houseId = value; }

    /** 栏位编号，跨栏信号为空 */
    @TableField("pen_id")
    private UUID penId;
    public UUID getPenId() { return penId; }
    public void setPenId(UUID value) { this.penId = value; }

    /** 触发时计数 */
    @TableField("observed")
    private Integer observed;
    public Integer getObserved() { return observed; }
    public void setObserved(Integer value) { this.observed = value; }

    /** 触发时阈值 */
    @TableField("threshold")
    private Integer threshold;
    public Integer getThreshold() { return threshold; }
    public void setThreshold(Integer value) { this.threshold = value; }

    /** 触发时规则版本 */
    @TableField("rule_version")
    private Long ruleVersion;
    public Long getRuleVersion() { return ruleVersion; }
    public void setRuleVersion(Long value) { this.ruleVersion = value; }
}
