package com.linyi.pighealth.clinical.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import java.util.UUID;

/** 处方实际执行药品批号。仅用于持久层，不直接作为 API 响应。 复合主键：使用显式 Mapper XML，不使用通用单主键 CRUD。 */
@TableName(value = "prescription_lot", autoResultMap = true)
public class PrescriptionLotEntity {
    /** 关联处方ID */
    @TableField("prescription_id")
    private UUID prescriptionId;

    /** 兽药目录版本ID */
    @TableField("medicine_revision_id")
    private UUID medicineRevisionId;

    /** 实际药品包装批号 */
    @TableField("lot_no")
    private String lotNo;

    /** 关联的处方执行动作 */
    @TableField("action")
    private String action;

    public UUID getPrescriptionId() { return prescriptionId; }
    public void setPrescriptionId(UUID prescriptionId) { this.prescriptionId = prescriptionId; }

    public UUID getMedicineRevisionId() { return medicineRevisionId; }
    public void setMedicineRevisionId(UUID medicineRevisionId) { this.medicineRevisionId = medicineRevisionId; }

    public String getLotNo() { return lotNo; }
    public void setLotNo(String lotNo) { this.lotNo = lotNo; }

    public String getAction() { return action; }
    public void setAction(String action) { this.action = action; }
}
