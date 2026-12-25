package com.linyi.pighealth.clinical.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import java.util.UUID;

/** 会诊对应原授权记录。仅用于持久层，不直接作为 API 响应。 复合主键：使用显式 Mapper XML，不使用通用单主键 CRUD。 */
@TableName(value = "consultation_grant", autoResultMap = true)
public class ConsultationGrantEntity {
    /** 会诊邀请ID */
    @TableField("consultation_id")
    private UUID consultationId;

    /** 受邀兽医原角色授权ID */
    @TableField("grant_id")
    private UUID grantId;

    public UUID getConsultationId() { return consultationId; }
    public void setConsultationId(UUID consultationId) { this.consultationId = consultationId; }

    public UUID getGrantId() { return grantId; }
    public void setGrantId(UUID grantId) { this.grantId = grantId; }
}
