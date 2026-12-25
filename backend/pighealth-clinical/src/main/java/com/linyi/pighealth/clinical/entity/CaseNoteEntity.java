package com.linyi.pighealth.clinical.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.OffsetDateTime;
import java.util.UUID;

/** 病例记录与专业确认。仅用于持久层，不直接作为 API 响应。 */
@TableName(value = "case_note", autoResultMap = true)
public class CaseNoteEntity {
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

    /** 病历记录类型 */
    @TableField("kind")
    private String kind;

    /** 作者账号ID */
    @TableField("author_id")
    private UUID authorId;

    /** 病例记录正文 */
    @TableField("body")
    private String body;

    /** 创建时间 */
    @TableField("created_at")
    private OffsetDateTime createdAt;

    /** 会诊邀请ID */
    @TableField("consultation_id")
    private UUID consultationId;

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }

    public UUID getFarmId() { return farmId; }
    public void setFarmId(UUID farmId) { this.farmId = farmId; }

    public UUID getCaseId() { return caseId; }
    public void setCaseId(UUID caseId) { this.caseId = caseId; }

    public UUID getRoundId() { return roundId; }
    public void setRoundId(UUID roundId) { this.roundId = roundId; }

    public String getKind() { return kind; }
    public void setKind(String kind) { this.kind = kind; }

    public UUID getAuthorId() { return authorId; }
    public void setAuthorId(UUID authorId) { this.authorId = authorId; }

    public String getBody() { return body; }
    public void setBody(String body) { this.body = body; }

    public OffsetDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(OffsetDateTime createdAt) { this.createdAt = createdAt; }

    public UUID getConsultationId() { return consultationId; }
    public void setConsultationId(UUID consultationId) { this.consultationId = consultationId; }
}
