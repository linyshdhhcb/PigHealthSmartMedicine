package com.linyi.pighealth.clinical.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.apache.ibatis.type.ArrayTypeHandler;

/** AI 建议人工采纳记录。仅用于持久层，不直接作为 API 响应。 */
@TableName(value = "case_adoption", autoResultMap = true)
public class CaseAdoptionEntity {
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

    /** 写入的病例记录ID */
    @TableField("note_id")
    private UUID noteId;

    /** 被采纳的 AI 回答ID */
    @TableField("message_id")
    private UUID messageId;

    /** 人工选中的证据 */
    @TableField(value = "selected_evidence", typeHandler = ArrayTypeHandler.class)
    private String[] selectedEvidence;

    /** 确认人账号ID */
    @TableField("confirmed_by")
    private UUID confirmedBy;

    /** 确认时间 */
    @TableField("confirmed_at")
    private OffsetDateTime confirmedAt;

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }

    public UUID getFarmId() { return farmId; }
    public void setFarmId(UUID farmId) { this.farmId = farmId; }

    public UUID getCaseId() { return caseId; }
    public void setCaseId(UUID caseId) { this.caseId = caseId; }

    public UUID getRoundId() { return roundId; }
    public void setRoundId(UUID roundId) { this.roundId = roundId; }

    public UUID getNoteId() { return noteId; }
    public void setNoteId(UUID noteId) { this.noteId = noteId; }

    public UUID getMessageId() { return messageId; }
    public void setMessageId(UUID messageId) { this.messageId = messageId; }

    public String[] getSelectedEvidence() { return selectedEvidence; }
    public void setSelectedEvidence(String[] selectedEvidence) { this.selectedEvidence = selectedEvidence; }

    public UUID getConfirmedBy() { return confirmedBy; }
    public void setConfirmedBy(UUID confirmedBy) { this.confirmedBy = confirmedBy; }

    public OffsetDateTime getConfirmedAt() { return confirmedAt; }
    public void setConfirmedAt(OffsetDateTime confirmedAt) { this.confirmedAt = confirmedAt; }
}
