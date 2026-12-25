package com.linyi.pighealth.farm.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.OffsetDateTime;
import java.util.UUID;

/** 报表导出文件。仅用于持久层，不直接作为 API 响应。 */
@TableName(value = "export_object", autoResultMap = true)
public class ExportObjectEntity {
    /** 主键ID */
    @TableId(value = "id", type = IdType.INPUT)
    private UUID id;

    /** 报表导出任务ID */
    @TableField("export_id")
    private UUID exportId;

    /** 导出文件是否已发布 */
    @TableField("published")
    private Boolean published;

    /** 创建时间 */
    @TableField("created_at")
    private OffsetDateTime createdAt;

    /** 导出文件内容摘要 */
    @TableField("digest")
    private String digest;

    /** 文件大小（字节） */
    @TableField("size_bytes")
    private Integer sizeBytes;

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }

    public UUID getExportId() { return exportId; }
    public void setExportId(UUID exportId) { this.exportId = exportId; }

    public Boolean getPublished() { return published; }
    public void setPublished(Boolean published) { this.published = published; }

    public OffsetDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(OffsetDateTime createdAt) { this.createdAt = createdAt; }

    public String getDigest() { return digest; }
    public void setDigest(String digest) { this.digest = digest; }

    public Integer getSizeBytes() { return sizeBytes; }
    public void setSizeBytes(Integer sizeBytes) { this.sizeBytes = sizeBytes; }
}
