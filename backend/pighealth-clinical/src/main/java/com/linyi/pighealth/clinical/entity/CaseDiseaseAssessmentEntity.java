package com.linyi.pighealth.clinical.entity;
import com.baomidou.mybatisplus.annotation.*;
import java.time.OffsetDateTime;
import java.util.UUID;

/** 主要疾病分类登记历史；不可修改。 */
@TableName("case_disease_assessment")
public class CaseDiseaseAssessmentEntity {
    /** 主键ID */ @TableId(value="id", type=IdType.INPUT) private UUID id;
    /** 猪场ID */ @TableField("farm_id") private UUID farmId;
    /** 病例ID */ @TableField("case_id") private UUID caseId;
    /** 轮次ID */ @TableField("round_id") private UUID roundId;
    /** 本轮版本 */ @TableField("revision") private int revision;
    /** 分类状态 */ @TableField("classification") private String classification;
    /** 疾病目录版本 */ @TableField("catalog_revision_id") private UUID catalogRevisionId;
    /** 专业确认记录 */ @TableField("confirmation_note_id") private UUID confirmationNoteId;
    /** 责任兽医账号 */ @TableField("author_id") private UUID authorId;
    /** 分类登记原因 */ @TableField("reason") private String reason;
    /** 登记时间 */ @TableField("created_at") private OffsetDateTime createdAt;
}
