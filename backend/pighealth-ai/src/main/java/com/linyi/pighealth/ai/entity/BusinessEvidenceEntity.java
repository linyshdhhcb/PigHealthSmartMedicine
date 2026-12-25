package com.linyi.pighealth.ai.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.linyi.pighealth.common.persistence.PostgresTextTypeHandler;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.apache.ibatis.type.ArrayTypeHandler;

/** AI 回答业务证据。仅用于持久层，不直接作为 API 响应。 */
@TableName(value = "business_evidence", autoResultMap = true)
public class BusinessEvidenceEntity {
    /** AI 消息ID */
    @TableId(value = "message_id", type = IdType.INPUT)
    private UUID messageId;

    /** 业务证据类型 */
    @TableField("kind")
    private String kind;

    /** 证据统计时点 */
    @TableField("as_of")
    private OffsetDateTime asOf;

    /** 病例数据版本 */
    @TableField("case_version")
    private Long caseVersion;

    /** 诊疗轮次ID */
    @TableField("round_id")
    private UUID roundId;

    /** 关联异常ID列表 */
    @TableField(value = "incident_ids", typeHandler = ArrayTypeHandler.class)
    private UUID[] incidentIds;

    /** 已授权业务事实快照 */
    @TableField(value = "facts", typeHandler = PostgresTextTypeHandler.class)
    private String facts;

    public UUID getMessageId() { return messageId; }
    public void setMessageId(UUID messageId) { this.messageId = messageId; }

    public String getKind() { return kind; }
    public void setKind(String kind) { this.kind = kind; }

    public OffsetDateTime getAsOf() { return asOf; }
    public void setAsOf(OffsetDateTime asOf) { this.asOf = asOf; }

    public Long getCaseVersion() { return caseVersion; }
    public void setCaseVersion(Long caseVersion) { this.caseVersion = caseVersion; }

    public UUID getRoundId() { return roundId; }
    public void setRoundId(UUID roundId) { this.roundId = roundId; }

    public UUID[] getIncidentIds() { return incidentIds; }
    public void setIncidentIds(UUID[] incidentIds) { this.incidentIds = incidentIds; }

    public String getFacts() { return facts; }
    public void setFacts(String facts) { this.facts = facts; }
}
