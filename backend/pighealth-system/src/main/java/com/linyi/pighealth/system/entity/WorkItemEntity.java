package com.linyi.pighealth.system.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.OffsetDateTime;
import java.util.UUID;

/** 业务待办事项。仅用于持久层，不直接作为 API 响应。 */
@TableName(value = "work_item", autoResultMap = true)
public class WorkItemEntity {
    /** 主键ID */
    @TableId(value = "id", type = IdType.INPUT)
    private UUID id;

    /** 待办所属空间 */
    @TableField("space")
    private String space;

    /** 所属猪场ID */
    @TableField("farm_id")
    private UUID farmId;

    /** 业务类型 */
    @TableField("kind")
    private String kind;

    /** 待办关联业务对象ID */
    @TableField("source_id")
    private UUID sourceId;

    /** 业务标题 */
    @TableField("title")
    private String title;

    /** 待办负责人账号ID */
    @TableField("assignee")
    private UUID assignee;

    /** 待办调度队列 */
    @TableField("queue")
    private String queue;

    /** 所在猪栏ID */
    @TableField("pen_id")
    private UUID penId;

    /** 角色类型 */
    @TableField("role")
    private String role;

    /** 优先级 */
    @TableField("priority")
    private String priority;

    /** 业务状态 */
    @TableField("status")
    private String status;

    /** 待办分派轮次号 */
    @TableField("round_no")
    private Integer roundNo;

    /** 乐观锁数据版本 */
    @TableField("row_version")
    private Long rowVersion;

    /** 办理截止时间 */
    @TableField("due_at")
    private OffsetDateTime dueAt;

    /** 创建时间 */
    @TableField("created_at")
    private OffsetDateTime createdAt;

    /** 关闭时间 */
    @TableField("closed_at")
    private OffsetDateTime closedAt;

    /** 处理结果说明 */
    @TableField("resolution")
    private String resolution;

    /** 已发送提醒的待办轮次 */
    @TableField("reminded_round")
    private Integer remindedRound;

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }

    public String getSpace() { return space; }
    public void setSpace(String space) { this.space = space; }

    public UUID getFarmId() { return farmId; }
    public void setFarmId(UUID farmId) { this.farmId = farmId; }

    public String getKind() { return kind; }
    public void setKind(String kind) { this.kind = kind; }

    public UUID getSourceId() { return sourceId; }
    public void setSourceId(UUID sourceId) { this.sourceId = sourceId; }

    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }

    public UUID getAssignee() { return assignee; }
    public void setAssignee(UUID assignee) { this.assignee = assignee; }

    public String getQueue() { return queue; }
    public void setQueue(String queue) { this.queue = queue; }

    public UUID getPenId() { return penId; }
    public void setPenId(UUID penId) { this.penId = penId; }

    public String getRole() { return role; }
    public void setRole(String role) { this.role = role; }

    public String getPriority() { return priority; }
    public void setPriority(String priority) { this.priority = priority; }

    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }

    public Integer getRoundNo() { return roundNo; }
    public void setRoundNo(Integer roundNo) { this.roundNo = roundNo; }

    public Long getRowVersion() { return rowVersion; }
    public void setRowVersion(Long rowVersion) { this.rowVersion = rowVersion; }

    public OffsetDateTime getDueAt() { return dueAt; }
    public void setDueAt(OffsetDateTime dueAt) { this.dueAt = dueAt; }

    public OffsetDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(OffsetDateTime createdAt) { this.createdAt = createdAt; }

    public OffsetDateTime getClosedAt() { return closedAt; }
    public void setClosedAt(OffsetDateTime closedAt) { this.closedAt = closedAt; }

    public String getResolution() { return resolution; }
    public void setResolution(String resolution) { this.resolution = resolution; }

    public Integer getRemindedRound() { return remindedRound; }
    public void setRemindedRound(Integer remindedRound) { this.remindedRound = remindedRound; }
}
