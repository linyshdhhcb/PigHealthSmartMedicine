package com.linyi.pighealth.clinical.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.util.UUID;

/** 处方药品明细。仅用于持久层，不直接作为 API 响应。 */
@TableName(value = "prescription_line", autoResultMap = true)
public class PrescriptionLineEntity {
    /** 主键ID */
    @TableId(value = "id", type = IdType.INPUT)
    private UUID id;

    /** 所属猪场ID */
    @TableField("farm_id")
    private UUID farmId;

    /** 关联处方ID */
    @TableField("prescription_id")
    private UUID prescriptionId;

    /** 兽药目录版本ID */
    @TableField("medicine_revision_id")
    private UUID medicineRevisionId;

    /** 处方用药要求 */
    @TableField("requirements")
    private String requirements;

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }

    public UUID getFarmId() { return farmId; }
    public void setFarmId(UUID farmId) { this.farmId = farmId; }

    public UUID getPrescriptionId() { return prescriptionId; }
    public void setPrescriptionId(UUID prescriptionId) { this.prescriptionId = prescriptionId; }

    public UUID getMedicineRevisionId() { return medicineRevisionId; }
    public void setMedicineRevisionId(UUID medicineRevisionId) { this.medicineRevisionId = medicineRevisionId; }

    public String getRequirements() { return requirements; }
    public void setRequirements(String requirements) { this.requirements = requirements; }
}
