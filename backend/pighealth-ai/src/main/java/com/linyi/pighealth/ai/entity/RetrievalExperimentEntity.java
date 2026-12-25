package com.linyi.pighealth.ai.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.linyi.pighealth.common.persistence.PostgresTextTypeHandler;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.apache.ibatis.type.ArrayTypeHandler;

/** 知识检索对照实验。仅用于持久层，不直接作为 API 响应。 */
@TableName(value = "retrieval_experiment", autoResultMap = true)
public class RetrievalExperimentEntity {
    /** 主键ID */
    @TableId(value = "id", type = IdType.INPUT)
    private UUID id;

    /** 所属猪场ID */
    @TableField("farm_id")
    private UUID farmId;

    /** 操作者账号ID */
    @TableField("actor")
    private UUID actor;

    /** 实验使用的模型配置ID */
    @TableField("profile_id")
    private UUID profileId;

    /** 索引构建ID列表 */
    @TableField(value = "build_ids", typeHandler = ArrayTypeHandler.class)
    private UUID[] buildIds;

    /** 检索对照实验报告 */
    @TableField(value = "report", typeHandler = PostgresTextTypeHandler.class)
    private String report;

    /** 创建时间 */
    @TableField("created_at")
    private OffsetDateTime createdAt;

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }

    public UUID getFarmId() { return farmId; }
    public void setFarmId(UUID farmId) { this.farmId = farmId; }

    public UUID getActor() { return actor; }
    public void setActor(UUID actor) { this.actor = actor; }

    public UUID getProfileId() { return profileId; }
    public void setProfileId(UUID profileId) { this.profileId = profileId; }

    public UUID[] getBuildIds() { return buildIds; }
    public void setBuildIds(UUID[] buildIds) { this.buildIds = buildIds; }

    public String getReport() { return report; }
    public void setReport(String report) { this.report = report; }

    public OffsetDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(OffsetDateTime createdAt) { this.createdAt = createdAt; }
}
