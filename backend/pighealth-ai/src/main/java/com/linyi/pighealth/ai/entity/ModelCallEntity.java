package com.linyi.pighealth.ai.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.OffsetDateTime;
import java.util.UUID;

/** 模型调用记录。仅用于持久层，不直接作为 API 响应。 */
@TableName(value = "model_call", autoResultMap = true)
public class ModelCallEntity {
    /** 主键ID */
    @TableId(value = "id", type = IdType.INPUT)
    private UUID id;

    /** 被调用模型配置ID */
    @TableField("profile_id")
    private UUID profileId;

    /** 所属猪场ID */
    @TableField("farm_id")
    private UUID farmId;

    /** 模型调用操作类型 */
    @TableField("operation")
    private String operation;

    /** 模型调用结果 */
    @TableField("outcome")
    private String outcome;

    /** 调用耗时（毫秒） */
    @TableField("duration_ms")
    private Long durationMs;

    /** 模型输入字符数 */
    @TableField("input_chars")
    private Integer inputChars;

    /** 创建时间 */
    @TableField("created_at")
    private OffsetDateTime createdAt;

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }

    public UUID getProfileId() { return profileId; }
    public void setProfileId(UUID profileId) { this.profileId = profileId; }

    public UUID getFarmId() { return farmId; }
    public void setFarmId(UUID farmId) { this.farmId = farmId; }

    public String getOperation() { return operation; }
    public void setOperation(String operation) { this.operation = operation; }

    public String getOutcome() { return outcome; }
    public void setOutcome(String outcome) { this.outcome = outcome; }

    public Long getDurationMs() { return durationMs; }
    public void setDurationMs(Long durationMs) { this.durationMs = durationMs; }

    public Integer getInputChars() { return inputChars; }
    public void setInputChars(Integer inputChars) { this.inputChars = inputChars; }

    public OffsetDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(OffsetDateTime createdAt) { this.createdAt = createdAt; }
}
