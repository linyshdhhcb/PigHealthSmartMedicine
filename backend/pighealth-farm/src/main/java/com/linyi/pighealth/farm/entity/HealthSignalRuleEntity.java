package com.linyi.pighealth.farm.entity;

import com.baomidou.mybatisplus.annotation.*;
import java.time.*;
import java.util.UUID;

@TableName(value = "health_signal_rule", autoResultMap = true)
public class HealthSignalRuleEntity {
    /** 最近扫描的猪场当地日期 */
    @TableField("last_scanned_day")
    private LocalDate lastScannedDay;
    public LocalDate getLastScannedDay() { return lastScannedDay; }
    public void setLastScannedDay(LocalDate day) { this.lastScannedDay = day; }

    /** 猪场编号 */
    @TableId(value = "farm_id", type = IdType.INPUT)
    private UUID farmId;
    public UUID getFarmId() { return farmId; }
    public void setFarmId(UUID value) { this.farmId = value; }

    /** 同栏当日异常数阈值，空表示停用 */
    @TableField("pen_limit")
    private Integer penLimit;
    public Integer getPenLimit() { return penLimit; }
    public void setPenLimit(Integer value) { this.penLimit = value; }

    /** 同舍当日异常栏数阈值，空表示停用 */
    @TableField("cross_limit")
    private Integer crossLimit;
    public Integer getCrossLimit() { return crossLimit; }
    public void setCrossLimit(Integer value) { this.crossLimit = value; }

    /** 规则版本 */
    @TableField("row_version")
    private Long rowVersion;
    public Long getRowVersion() { return rowVersion; }
    public void setRowVersion(Long value) { this.rowVersion = value; }
}
