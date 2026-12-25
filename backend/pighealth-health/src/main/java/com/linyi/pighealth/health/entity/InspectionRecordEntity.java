package com.linyi.pighealth.health.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.linyi.pighealth.common.persistence.PostgresTextTypeHandler;
import java.time.OffsetDateTime;
import java.util.UUID;

/** 实际巡检记录。仅用于持久层，不直接作为 API 响应。 */
@TableName(value = "inspection_record", autoResultMap = true)
public class InspectionRecordEntity {
    /** 主键ID */
    @TableId(value = "id", type = IdType.INPUT)
    private UUID id;

    /** 所属猪场ID */
    @TableField("farm_id")
    private UUID farmId;

    /** 关联巡检任务ID */
    @TableField("task_id")
    private UUID taskId;

    /** 作者账号ID */
    @TableField("author")
    private UUID author;

    /** 实际巡检观察时间 */
    @TableField("observed_at")
    private OffsetDateTime observedAt;

    /** 巡检观察头数 */
    @TableField("observed_count")
    private Integer observedCount;

    /** 巡检结果（正常或异常） */
    @TableField("outcome")
    private String outcome;

    /** 巡检项填写结果 */
    @TableField(value = "answers", typeHandler = PostgresTextTypeHandler.class)
    private String answers;

    /** 补充备注 */
    @TableField("notes")
    private String notes;

    /** 巡检时位置与存栏快照 */
    @TableField(value = "snapshot", typeHandler = PostgresTextTypeHandler.class)
    private String snapshot;

    /** 乐观锁数据版本 */
    @TableField("row_version")
    private Long rowVersion;

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }

    public UUID getFarmId() { return farmId; }
    public void setFarmId(UUID farmId) { this.farmId = farmId; }

    public UUID getTaskId() { return taskId; }
    public void setTaskId(UUID taskId) { this.taskId = taskId; }

    public UUID getAuthor() { return author; }
    public void setAuthor(UUID author) { this.author = author; }

    public OffsetDateTime getObservedAt() { return observedAt; }
    public void setObservedAt(OffsetDateTime observedAt) { this.observedAt = observedAt; }

    public Integer getObservedCount() { return observedCount; }
    public void setObservedCount(Integer observedCount) { this.observedCount = observedCount; }

    public String getOutcome() { return outcome; }
    public void setOutcome(String outcome) { this.outcome = outcome; }

    public String getAnswers() { return answers; }
    public void setAnswers(String answers) { this.answers = answers; }

    public String getNotes() { return notes; }
    public void setNotes(String notes) { this.notes = notes; }

    public String getSnapshot() { return snapshot; }
    public void setSnapshot(String snapshot) { this.snapshot = snapshot; }

    public Long getRowVersion() { return rowVersion; }
    public void setRowVersion(Long rowVersion) { this.rowVersion = rowVersion; }
}
