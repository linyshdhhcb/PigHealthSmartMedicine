package com.linyi.pighealth.health.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.linyi.pighealth.common.persistence.PostgresTextTypeHandler;
import java.time.OffsetDateTime;
import java.util.UUID;

/** 健康巡检计划。仅用于持久层，不直接作为 API 响应。 */
@TableName(value = "inspection_plan", autoResultMap = true)
public class InspectionPlanEntity {
    /** 主键ID */
    @TableId(value = "id", type = IdType.INPUT)
    private UUID id;

    /** 所属猪场ID */
    @TableField("farm_id")
    private UUID farmId;

    /** 业务名称 */
    @TableField("name")
    private String name;

    /** 猪群批次ID */
    @TableField("batch_id")
    private UUID batchId;

    /** 所在猪栏ID */
    @TableField("pen_id")
    private UUID penId;

    /** 巡检执行成员ID */
    @TableField("member_id")
    private UUID memberId;

    /** 巡检检查项 */
    @TableField(value = "checklist", typeHandler = PostgresTextTypeHandler.class)
    private String checklist;

    /** 猪场所在时区 */
    @TableField("timezone")
    private String timezone;

    /** 巡检周期（天） */
    @TableField("cadence_days")
    private Integer cadenceDays;

    /** 任务办理时限（分钟） */
    @TableField("deadline_minutes")
    private Integer deadlineMinutes;

    /** 下次派单时间 */
    @TableField("next_at")
    private OffsetDateTime nextAt;

    /** 业务状态 */
    @TableField("status")
    private String status;

    /** 乐观锁数据版本 */
    @TableField("row_version")
    private Long rowVersion;

    /** 上一版巡检计划ID */
    @TableField("previous_id")
    private UUID previousId;

    /** 巡检计划系列ID */
    @TableField("series_id")
    private UUID seriesId;

    /** 业务修订版本号 */
    @TableField("revision")
    private Integer revision;

    /** 版本修订原因 */
    @TableField("revision_reason")
    private String revisionReason;

    /** 修订人账号ID */
    @TableField("revised_by")
    private UUID revisedBy;

    /** 修订时间 */
    @TableField("revised_at")
    private OffsetDateTime revisedAt;

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }

    public UUID getFarmId() { return farmId; }
    public void setFarmId(UUID farmId) { this.farmId = farmId; }

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }

    public UUID getBatchId() { return batchId; }
    public void setBatchId(UUID batchId) { this.batchId = batchId; }

    public UUID getPenId() { return penId; }
    public void setPenId(UUID penId) { this.penId = penId; }

    public UUID getMemberId() { return memberId; }
    public void setMemberId(UUID memberId) { this.memberId = memberId; }

    public String getChecklist() { return checklist; }
    public void setChecklist(String checklist) { this.checklist = checklist; }

    public String getTimezone() { return timezone; }
    public void setTimezone(String timezone) { this.timezone = timezone; }

    public Integer getCadenceDays() { return cadenceDays; }
    public void setCadenceDays(Integer cadenceDays) { this.cadenceDays = cadenceDays; }

    public Integer getDeadlineMinutes() { return deadlineMinutes; }
    public void setDeadlineMinutes(Integer deadlineMinutes) { this.deadlineMinutes = deadlineMinutes; }

    public OffsetDateTime getNextAt() { return nextAt; }
    public void setNextAt(OffsetDateTime nextAt) { this.nextAt = nextAt; }

    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }

    public Long getRowVersion() { return rowVersion; }
    public void setRowVersion(Long rowVersion) { this.rowVersion = rowVersion; }

    public UUID getPreviousId() { return previousId; }
    public void setPreviousId(UUID previousId) { this.previousId = previousId; }

    public UUID getSeriesId() { return seriesId; }
    public void setSeriesId(UUID seriesId) { this.seriesId = seriesId; }

    public Integer getRevision() { return revision; }
    public void setRevision(Integer revision) { this.revision = revision; }

    public String getRevisionReason() { return revisionReason; }
    public void setRevisionReason(String revisionReason) { this.revisionReason = revisionReason; }

    public UUID getRevisedBy() { return revisedBy; }
    public void setRevisedBy(UUID revisedBy) { this.revisedBy = revisedBy; }

    public OffsetDateTime getRevisedAt() { return revisedAt; }
    public void setRevisedAt(OffsetDateTime revisedAt) { this.revisedAt = revisedAt; }
}
