package com.linyi.pighealth.ai.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.OffsetDateTime;
import java.util.UUID;

/** 模型配置版本。仅用于持久层，不直接作为 API 响应。 */
@TableName(value = "model_profile", autoResultMap = true)
public class ModelProfileEntity {
    /** 主键ID */
    @TableId(value = "id", type = IdType.INPUT)
    private UUID id;

    /** 模型配置编码 */
    @TableField("code")
    private String code;

    /** 配置修订版本号 */
    @TableField("revision")
    private Integer revision;

    /** 业务标题 */
    @TableField("title")
    private String title;

    /** 用途 */
    @TableField("purpose")
    private String purpose;

    /** 服务端点配置标识 */
    @TableField("endpoint_ref")
    private String endpointRef;

    /** 模型服务地址 */
    @TableField("endpoint_url")
    private String endpointUrl;

    /** 模型名称 */
    @TableField("model_name")
    private String modelName;

    /** 模型自身版本标识 */
    @TableField("model_revision")
    private String modelRevision;

    /** 模型获准处理的数据范围 */
    @TableField("permitted_scope")
    private String permittedScope;

    /** 所属猪场ID */
    @TableField("farm_id")
    private UUID farmId;

    /** 向量维度 */
    @TableField("dimensions")
    private Integer dimensions;

    /** 最大输入字符数 */
    @TableField("max_input_chars")
    private Integer maxInputChars;

    /** 模型调用超时（秒） */
    @TableField("timeout_seconds")
    private Integer timeoutSeconds;

    /** 是否启用 */
    @TableField("enabled")
    private Boolean enabled;

    /** 连接测试成功时间 */
    @TableField("verified_at")
    private OffsetDateTime verifiedAt;

    /** 创建人账号ID */
    @TableField("created_by")
    private UUID createdBy;

    /** 创建时间 */
    @TableField("created_at")
    private OffsetDateTime createdAt;

    /** 乐观锁数据版本 */
    @TableField("row_version")
    private Long rowVersion;

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }

    public String getCode() { return code; }
    public void setCode(String code) { this.code = code; }

    public Integer getRevision() { return revision; }
    public void setRevision(Integer revision) { this.revision = revision; }

    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }

    public String getPurpose() { return purpose; }
    public void setPurpose(String purpose) { this.purpose = purpose; }

    public String getEndpointRef() { return endpointRef; }
    public void setEndpointRef(String endpointRef) { this.endpointRef = endpointRef; }

    public String getEndpointUrl() { return endpointUrl; }
    public void setEndpointUrl(String endpointUrl) { this.endpointUrl = endpointUrl; }

    public String getModelName() { return modelName; }
    public void setModelName(String modelName) { this.modelName = modelName; }

    public String getModelRevision() { return modelRevision; }
    public void setModelRevision(String modelRevision) { this.modelRevision = modelRevision; }

    public String getPermittedScope() { return permittedScope; }
    public void setPermittedScope(String permittedScope) { this.permittedScope = permittedScope; }

    public UUID getFarmId() { return farmId; }
    public void setFarmId(UUID farmId) { this.farmId = farmId; }

    public Integer getDimensions() { return dimensions; }
    public void setDimensions(Integer dimensions) { this.dimensions = dimensions; }

    public Integer getMaxInputChars() { return maxInputChars; }
    public void setMaxInputChars(Integer maxInputChars) { this.maxInputChars = maxInputChars; }

    public Integer getTimeoutSeconds() { return timeoutSeconds; }
    public void setTimeoutSeconds(Integer timeoutSeconds) { this.timeoutSeconds = timeoutSeconds; }

    public Boolean getEnabled() { return enabled; }
    public void setEnabled(Boolean enabled) { this.enabled = enabled; }

    public OffsetDateTime getVerifiedAt() { return verifiedAt; }
    public void setVerifiedAt(OffsetDateTime verifiedAt) { this.verifiedAt = verifiedAt; }

    public UUID getCreatedBy() { return createdBy; }
    public void setCreatedBy(UUID createdBy) { this.createdBy = createdBy; }

    public OffsetDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(OffsetDateTime createdAt) { this.createdAt = createdAt; }

    public Long getRowVersion() { return rowVersion; }
    public void setRowVersion(Long rowVersion) { this.rowVersion = rowVersion; }
}
