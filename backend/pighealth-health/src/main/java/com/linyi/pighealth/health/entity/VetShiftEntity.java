package com.linyi.pighealth.health.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.OffsetDateTime;
import java.util.UUID;

/** 兽医值班时段。仅用于持久层，不直接作为 API 响应。 */
@TableName(value = "vet_shift", autoResultMap = true)
public class VetShiftEntity {
    /** 主键ID */
    @TableId(value = "id", type = IdType.INPUT)
    private UUID id;

    /** 所属猪场ID */
    @TableField("farm_id")
    private UUID farmId;

    /** 值班兽医成员ID */
    @TableField("member_id")
    private UUID memberId;

    /** 时段开始时间 */
    @TableField("starts_at")
    private OffsetDateTime startsAt;

    /** 时段结束时间 */
    @TableField("ends_at")
    private OffsetDateTime endsAt;

    /** 乐观锁数据版本 */
    @TableField("row_version")
    private Long rowVersion;

    /** 业务状态 */
    @TableField("status")
    private String status;

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }

    public UUID getFarmId() { return farmId; }
    public void setFarmId(UUID farmId) { this.farmId = farmId; }

    public UUID getMemberId() { return memberId; }
    public void setMemberId(UUID memberId) { this.memberId = memberId; }

    public OffsetDateTime getStartsAt() { return startsAt; }
    public void setStartsAt(OffsetDateTime startsAt) { this.startsAt = startsAt; }

    public OffsetDateTime getEndsAt() { return endsAt; }
    public void setEndsAt(OffsetDateTime endsAt) { this.endsAt = endsAt; }

    public Long getRowVersion() { return rowVersion; }
    public void setRowVersion(Long rowVersion) { this.rowVersion = rowVersion; }

    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
}
