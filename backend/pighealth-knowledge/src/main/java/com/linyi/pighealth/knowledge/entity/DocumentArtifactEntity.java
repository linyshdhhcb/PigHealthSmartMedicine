package com.linyi.pighealth.knowledge.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.linyi.pighealth.common.persistence.PostgresTextTypeHandler;
import java.time.OffsetDateTime;
import java.util.UUID;

/** 文档解析产物。仅用于持久层，不直接作为 API 响应。 */
@TableName(value = "document_artifact", autoResultMap = true)
public class DocumentArtifactEntity {
    /** 文档版本ID */
    @TableId(value = "revision_id", type = IdType.INPUT)
    private UUID revisionId;

    /** 索引处理任务ID */
    @TableField("job_id")
    private UUID jobId;

    /** 文档解析 Markdown 正文 */
    @TableField("markdown")
    private String markdown;

    /** 文档解析质量报告 */
    @TableField(value = "report", typeHandler = PostgresTextTypeHandler.class)
    private String report;

    /** 解析产物清单 */
    @TableField(value = "manifest", typeHandler = PostgresTextTypeHandler.class)
    private String manifest;

    /** 报告内容摘要 */
    @TableField("report_digest")
    private String reportDigest;

    /** 创建时间 */
    @TableField("created_at")
    private OffsetDateTime createdAt;

    public UUID getRevisionId() { return revisionId; }
    public void setRevisionId(UUID revisionId) { this.revisionId = revisionId; }

    public UUID getJobId() { return jobId; }
    public void setJobId(UUID jobId) { this.jobId = jobId; }

    public String getMarkdown() { return markdown; }
    public void setMarkdown(String markdown) { this.markdown = markdown; }

    public String getReport() { return report; }
    public void setReport(String report) { this.report = report; }

    public String getManifest() { return manifest; }
    public void setManifest(String manifest) { this.manifest = manifest; }

    public String getReportDigest() { return reportDigest; }
    public void setReportDigest(String reportDigest) { this.reportDigest = reportDigest; }

    public OffsetDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(OffsetDateTime createdAt) { this.createdAt = createdAt; }
}
