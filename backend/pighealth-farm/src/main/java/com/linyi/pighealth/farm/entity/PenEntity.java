package com.linyi.pighealth.farm.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.util.UUID;

/** 猪栏档案。仅用于持久层，不直接作为 API 响应。 */
@TableName(value = "pen", autoResultMap = true)
public class PenEntity {
    /** 主键ID */
    @TableId(value = "id", type = IdType.INPUT)
    private UUID id;

    /** 所属猪场ID */
    @TableField("farm_id")
    private UUID farmId;

    /** 所属猪舍ID */
    @TableField("house_id")
    private UUID houseId;

    /** 猪栏编码 */
    @TableField("code")
    private String code;

    /** 业务名称 */
    @TableField("name")
    private String name;

    /** 是否启用 */
    @TableField("enabled")
    private Boolean enabled;

    /** 乐观锁数据版本 */
    @TableField("row_version")
    private Long rowVersion;

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }

    public UUID getFarmId() { return farmId; }
    public void setFarmId(UUID farmId) { this.farmId = farmId; }

    public UUID getHouseId() { return houseId; }
    public void setHouseId(UUID houseId) { this.houseId = houseId; }

    public String getCode() { return code; }
    public void setCode(String code) { this.code = code; }

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }

    public Boolean getEnabled() { return enabled; }
    public void setEnabled(Boolean enabled) { this.enabled = enabled; }

    public Long getRowVersion() { return rowVersion; }
    public void setRowVersion(Long rowVersion) { this.rowVersion = rowVersion; }
}
