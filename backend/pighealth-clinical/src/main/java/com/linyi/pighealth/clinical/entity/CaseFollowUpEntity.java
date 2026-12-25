package com.linyi.pighealth.clinical.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.OffsetDateTime;
import java.util.UUID;

/** 病例复查记录。仅用于持久层，不直接作为 API 响应。 */
@TableName(value = "case_follow_up", autoResultMap = true)
public class CaseFollowUpEntity {
    /** 主键ID */
    @TableId(value = "id", type = IdType.INPUT)
    private UUID id;

    /** 所属猪场ID */
    @TableField("farm_id")
    private UUID farmId;

    /** 病例ID */
    @TableField("case_id")
    private UUID caseId;

    /** 诊疗轮次ID */
    @TableField("round_id")
    private UUID roundId;

    /** 作者账号ID */
    @TableField("author_id")
    private UUID authorId;

    /** 复查发现情况 */
    @TableField("findings")
    private String findings;

    /** 剩余待处理事项 */
    @TableField("remaining")
    private String remaining;

    /** 后续处置建议 */
    @TableField("next_steps")
    private String nextSteps;

    /** 病例复查结论 */
    @TableField("decision")
    private String decision;

    /** 复查时间 */
    @TableField("reviewed_at")
    private OffsetDateTime reviewedAt;

    /** 病例数据版本 */
    @TableField("case_version")
    private Long caseVersion;

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }

    public UUID getFarmId() { return farmId; }
    public void setFarmId(UUID farmId) { this.farmId = farmId; }

    public UUID getCaseId() { return caseId; }
    public void setCaseId(UUID caseId) { this.caseId = caseId; }

    public UUID getRoundId() { return roundId; }
    public void setRoundId(UUID roundId) { this.roundId = roundId; }

    public UUID getAuthorId() { return authorId; }
    public void setAuthorId(UUID authorId) { this.authorId = authorId; }

    public String getFindings() { return findings; }
    public void setFindings(String findings) { this.findings = findings; }

    public String getRemaining() { return remaining; }
    public void setRemaining(String remaining) { this.remaining = remaining; }

    public String getNextSteps() { return nextSteps; }
    public void setNextSteps(String nextSteps) { this.nextSteps = nextSteps; }

    public String getDecision() { return decision; }
    public void setDecision(String decision) { this.decision = decision; }

    public OffsetDateTime getReviewedAt() { return reviewedAt; }
    public void setReviewedAt(OffsetDateTime reviewedAt) { this.reviewedAt = reviewedAt; }

    public Long getCaseVersion() { return caseVersion; }
    public void setCaseVersion(Long caseVersion) { this.caseVersion = caseVersion; }
}
