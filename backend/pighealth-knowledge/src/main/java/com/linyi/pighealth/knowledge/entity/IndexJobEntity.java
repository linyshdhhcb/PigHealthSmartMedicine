package com.linyi.pighealth.knowledge.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.OffsetDateTime;
import java.util.UUID;

/** 文档索引处理任务。仅用于持久层，不直接作为 API 响应。 */
@TableName(value = "index_job", autoResultMap = true)
public class IndexJobEntity {
    /** 主键ID */
    @TableId(value = "id", type = IdType.INPUT)
    private UUID id;

    /** 所属猪场ID */
    @TableField("farm_id")
    private UUID farmId;

    /** 数据范围标识 */
    @TableField("scope_key")
    private String scopeKey;

    /** 文档版本ID */
    @TableField("revision_id")
    private UUID revisionId;

    /** 当前尝试次数 */
    @TableField("attempt")
    private Integer attempt;

    /** 索引任务状态 */
    @TableField("state")
    private String state;

    /** 当前文档处理阶段 */
    @TableField("stage")
    private String stage;

    /** 任务租约截止时间 */
    @TableField("lease_until")
    private OffsetDateTime leaseUntil;

    /** 处理任务的工作进程标识 */
    @TableField("worker_id")
    private UUID workerId;

    /** 下次任务尝试时间 */
    @TableField("next_run_at")
    private OffsetDateTime nextRunAt;

    /** 失败错误码 */
    @TableField("error_code")
    private String errorCode;

    /** 创建时间 */
    @TableField("created_at")
    private OffsetDateTime createdAt;

    /** 执行完成时间 */
    @TableField("finished_at")
    private OffsetDateTime finishedAt;

    /** 乐观锁数据版本 */
    @TableField("row_version")
    private Long rowVersion;

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }

    public UUID getFarmId() { return farmId; }
    public void setFarmId(UUID farmId) { this.farmId = farmId; }

    public String getScopeKey() { return scopeKey; }
    public void setScopeKey(String scopeKey) { this.scopeKey = scopeKey; }

    public UUID getRevisionId() { return revisionId; }
    public void setRevisionId(UUID revisionId) { this.revisionId = revisionId; }

    public Integer getAttempt() { return attempt; }
    public void setAttempt(Integer attempt) { this.attempt = attempt; }

    public String getState() { return state; }
    public void setState(String state) { this.state = state; }

    public String getStage() { return stage; }
    public void setStage(String stage) { this.stage = stage; }

    public OffsetDateTime getLeaseUntil() { return leaseUntil; }
    public void setLeaseUntil(OffsetDateTime leaseUntil) { this.leaseUntil = leaseUntil; }

    public UUID getWorkerId() { return workerId; }
    public void setWorkerId(UUID workerId) { this.workerId = workerId; }

    public OffsetDateTime getNextRunAt() { return nextRunAt; }
    public void setNextRunAt(OffsetDateTime nextRunAt) { this.nextRunAt = nextRunAt; }

    public String getErrorCode() { return errorCode; }
    public void setErrorCode(String errorCode) { this.errorCode = errorCode; }

    public OffsetDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(OffsetDateTime createdAt) { this.createdAt = createdAt; }

    public OffsetDateTime getFinishedAt() { return finishedAt; }
    public void setFinishedAt(OffsetDateTime finishedAt) { this.finishedAt = finishedAt; }

    public Long getRowVersion() { return rowVersion; }
    public void setRowVersion(Long rowVersion) { this.rowVersion = rowVersion; }
}
