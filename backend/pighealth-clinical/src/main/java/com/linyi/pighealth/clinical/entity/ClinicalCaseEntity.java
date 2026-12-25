package com.linyi.pighealth.clinical.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.OffsetDateTime;
import java.util.UUID;

/** 诊疗病例。仅用于持久层，不直接作为 API 响应。 */
@TableName(value = "clinical_case", autoResultMap = true)
public class ClinicalCaseEntity {
    /** 主键ID */
    @TableId(value = "id", type = IdType.INPUT)
    private UUID id;

    /** 所属猪场ID */
    @TableField("farm_id")
    private UUID farmId;

    /** 病例编号 */
    @TableField("case_no")
    private String caseNo;

    /** 责任兽医账号ID */
    @TableField("owner_vet_id")
    private UUID ownerVetId;

    /** 病例处置阶段 */
    @TableField("status")
    private String status;

    /** 当前诊疗轮次ID */
    @TableField("current_round_id")
    private UUID currentRoundId;

    /** 创建时间 */
    @TableField("created_at")
    private OffsetDateTime createdAt;

    /** 更新时间 */
    @TableField("updated_at")
    private OffsetDateTime updatedAt;

    /** 乐观锁数据版本 */
    @TableField("row_version")
    private Long rowVersion;

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }

    public UUID getFarmId() { return farmId; }
    public void setFarmId(UUID farmId) { this.farmId = farmId; }

    public String getCaseNo() { return caseNo; }
    public void setCaseNo(String caseNo) { this.caseNo = caseNo; }

    public UUID getOwnerVetId() { return ownerVetId; }
    public void setOwnerVetId(UUID ownerVetId) { this.ownerVetId = ownerVetId; }

    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }

    public UUID getCurrentRoundId() { return currentRoundId; }
    public void setCurrentRoundId(UUID currentRoundId) { this.currentRoundId = currentRoundId; }

    public OffsetDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(OffsetDateTime createdAt) { this.createdAt = createdAt; }

    public OffsetDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(OffsetDateTime updatedAt) { this.updatedAt = updatedAt; }

    public Long getRowVersion() { return rowVersion; }
    public void setRowVersion(Long rowVersion) { this.rowVersion = rowVersion; }
}
