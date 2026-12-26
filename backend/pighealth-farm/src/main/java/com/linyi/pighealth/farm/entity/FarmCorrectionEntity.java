package com.linyi.pighealth.farm.entity;

import com.baomidou.mybatisplus.annotation.*;
import java.time.OffsetDateTime;
import java.util.UUID;

@TableName(value = "farm_correction", autoResultMap = true)
public class FarmCorrectionEntity {
    /** 更正记录编号 */
    @TableId(value = "id", type = IdType.INPUT)
    private UUID id;
    public UUID getId() { return id; }
    public void setId(UUID value) { this.id = value; }

    /** 所属猪场编号 */
    @TableField("farm_id")
    private UUID farmId;
    public UUID getFarmId() { return farmId; }
    public void setFarmId(UUID value) { this.farmId = value; }

    /** 更正对象类别，场舍、栏位、耳标、体重或病例关联 */
    @TableField("kind")
    private String kind;
    public String getKind() { return kind; }
    public void setKind(String value) { this.kind = value; }

    /** 对应场舍、栏位、个体、称重或病例关联记录编号 */
    @TableField("target_id")
    private UUID targetId;
    public UUID getTargetId() { return targetId; }
    public void setTargetId(UUID value) { this.targetId = value; }

    /** 更正前场舍、栏位或个体的版本 */
    @TableField("source_version")
    private Long sourceVersion;
    public Long getSourceVersion() { return sourceVersion; }
    public void setSourceVersion(Long value) { this.sourceVersion = value; }

    /** 更正前的值或关联状态 */
    @TableField("previous_value")
    private String previousValue;
    public String getPreviousValue() { return previousValue; }
    public void setPreviousValue(String value) { this.previousValue = value; }

    /** 更正后的值或关联状态 */
    @TableField("replacement")
    private String replacement;
    public String getReplacement() { return replacement; }
    public void setReplacement(String value) { this.replacement = value; }

    /** 更正理由，仅对授权人员显示 */
    @TableField("reason")
    private String reason;
    public String getReason() { return reason; }
    public void setReason(String value) { this.reason = value; }

    /** 执行更正的账号编号 */
    @TableField("actor")
    private UUID actor;
    public UUID getActor() { return actor; }
    public void setActor(UUID value) { this.actor = value; }

    /** 服务端登记时间 */
    @TableField("created_at")
    private OffsetDateTime createdAt;
    public OffsetDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(OffsetDateTime value) { this.createdAt = value; }
}
