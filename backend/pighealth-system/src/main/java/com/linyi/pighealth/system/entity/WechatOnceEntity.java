package com.linyi.pighealth.system.entity;

import com.baomidou.mybatisplus.annotation.*;
import java.util.UUID;

@TableName(value="wechat_once", autoResultMap=true)
public class WechatOnceEntity {
    /** 微信绑定 */
    @TableId(value="binding_id",type=IdType.INPUT)
    private UUID bindingId;
    public UUID getBindingId() { return bindingId; }
    public void setBindingId(UUID value) { bindingId=value; }
    /** 授权会话 */
    @TableField("session_id")
    private UUID sessionId;
    public UUID getSessionId() { return sessionId; }
    public void setSessionId(UUID value) { this.sessionId = value; }
    /** 授权猪场 */
    @TableField("farm_id")
    private UUID farmId;
    public UUID getFarmId() { return farmId; }
    public void setFarmId(UUID value) { this.farmId = value; }
    /** 授权上下文 */
    @TableField("context_epoch")
    private Long contextEpoch;
    public Long getContextEpoch() { return contextEpoch; }
    public void setContextEpoch(Long value) { this.contextEpoch = value; }
    /** 模板编号 */
    @TableField("template_id")
    private String templateId;
    public String getTemplateId() { return templateId; }
    public void setTemplateId(String value) { this.templateId = value; }
    /** 待投递密文 */
    @TableField("envelope")
    private String envelope;
    public String getEnvelope() { return envelope; }
    public void setEnvelope(String value) { this.envelope = value; }
    /** 授权时间 */
    @TableField("granted_at")
    private java.time.OffsetDateTime grantedAt;
    public java.time.OffsetDateTime getGrantedAt() { return grantedAt; }
    public void setGrantedAt(java.time.OffsetDateTime value) { this.grantedAt = value; }
    /** 通知编号 */
    @TableField("notification_id")
    private UUID notificationId;
    public UUID getNotificationId() { return notificationId; }
    public void setNotificationId(UUID value) { this.notificationId = value; }
    /** 状态 */
    @TableField("state")
    private String state;
    public String getState() { return state; }
    public void setState(String value) { this.state = value; }
}
