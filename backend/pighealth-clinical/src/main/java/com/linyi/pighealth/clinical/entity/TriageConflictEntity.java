package com.linyi.pighealth.clinical.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import java.util.UUID;

/** 接诊竞争冲突记录。仅用于持久层，不直接作为 API 响应。 复合主键：使用显式 Mapper XML，不使用通用单主键 CRUD。 */
@TableName(value = "triage_conflict", autoResultMap = true)
public class TriageConflictEntity {
    /** 待办事项ID */
    @TableField("work_id")
    private UUID workId;

    /** 竞争接诊候选人账号ID */
    @TableField("candidate")
    private UUID candidate;

    /** 接诊前异常版本 */
    @TableField("previous_version")
    private Long previousVersion;

    public UUID getWorkId() { return workId; }
    public void setWorkId(UUID workId) { this.workId = workId; }

    public UUID getCandidate() { return candidate; }
    public void setCandidate(UUID candidate) { this.candidate = candidate; }

    public Long getPreviousVersion() { return previousVersion; }
    public void setPreviousVersion(Long previousVersion) { this.previousVersion = previousVersion; }
}
