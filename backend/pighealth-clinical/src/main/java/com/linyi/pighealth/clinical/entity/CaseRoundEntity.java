package com.linyi.pighealth.clinical.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.OffsetDateTime;
import java.util.UUID;

/** 病例诊疗轮次。仅用于持久层，不直接作为 API 响应。 */
@TableName(value = "case_round", autoResultMap = true)
public class CaseRoundEntity {
    /** 主键ID */
    @TableId(value = "id", type = IdType.INPUT)
    private UUID id;

    /** 所属猪场ID */
    @TableField("farm_id")
    private UUID farmId;

    /** 病例ID */
    @TableField("case_id")
    private UUID caseId;

    /** 业务处理轮次号 */
    @TableField("round_no")
    private Integer roundNo;

    /** 启用时间 */
    @TableField("opened_at")
    private OffsetDateTime openedAt;

    /** 关闭时间 */
    @TableField("closed_at")
    private OffsetDateTime closedAt;

    /** 该轮次结案结论 */
    @TableField("conclusion")
    private String conclusion;

    /** 允许相关人员查看的结案摘要 */
    @TableField("public_summary")
    private String publicSummary;

    /** 重开原因 */
    @TableField("reopened_reason")
    private String reopenedReason;

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }

    public UUID getFarmId() { return farmId; }
    public void setFarmId(UUID farmId) { this.farmId = farmId; }

    public UUID getCaseId() { return caseId; }
    public void setCaseId(UUID caseId) { this.caseId = caseId; }

    public Integer getRoundNo() { return roundNo; }
    public void setRoundNo(Integer roundNo) { this.roundNo = roundNo; }

    public OffsetDateTime getOpenedAt() { return openedAt; }
    public void setOpenedAt(OffsetDateTime openedAt) { this.openedAt = openedAt; }

    public OffsetDateTime getClosedAt() { return closedAt; }
    public void setClosedAt(OffsetDateTime closedAt) { this.closedAt = closedAt; }

    public String getConclusion() { return conclusion; }
    public void setConclusion(String conclusion) { this.conclusion = conclusion; }

    public String getPublicSummary() { return publicSummary; }
    public void setPublicSummary(String publicSummary) { this.publicSummary = publicSummary; }

    public String getReopenedReason() { return reopenedReason; }
    public void setReopenedReason(String reopenedReason) { this.reopenedReason = reopenedReason; }
}
