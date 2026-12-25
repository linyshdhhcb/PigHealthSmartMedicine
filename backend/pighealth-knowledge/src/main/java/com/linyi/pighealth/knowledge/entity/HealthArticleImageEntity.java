package com.linyi.pighealth.knowledge.entity;

import com.baomidou.mybatisplus.annotation.*;
import java.util.UUID;
import java.time.OffsetDateTime;

@TableName(value="health_article_image", autoResultMap=true)
public class HealthArticleImageEntity {
    @TableId(value="id",type=IdType.INPUT)
    private UUID id;
    @TableField("uploaded_by")
    private UUID uploadedBy;
    @TableField("media_type")
    private String mediaType;
    @TableField("digest")
    private String digest;
    @TableField("byte_size")
    private Integer byteSize;
    @TableField("width")
    private Integer width;
    @TableField("height")
    private Integer height;
    @TableField("created_at")
    private OffsetDateTime createdAt;
    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }
    public UUID getUploadedBy() { return uploadedBy; }
    public void setUploadedBy(UUID uploadedBy) { this.uploadedBy = uploadedBy; }
    public String getMediaType() { return mediaType; }
    public void setMediaType(String mediaType) { this.mediaType = mediaType; }
    public String getDigest() { return digest; }
    public void setDigest(String digest) { this.digest = digest; }
    public Integer getByteSize() { return byteSize; }
    public void setByteSize(Integer byteSize) { this.byteSize = byteSize; }
    public Integer getWidth() { return width; }
    public void setWidth(Integer width) { this.width = width; }
    public Integer getHeight() { return height; }
    public void setHeight(Integer height) { this.height = height; }
    public OffsetDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(OffsetDateTime createdAt) { this.createdAt = createdAt; }
}
