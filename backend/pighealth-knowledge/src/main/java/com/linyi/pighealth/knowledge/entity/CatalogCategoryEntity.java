package com.linyi.pighealth.knowledge.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.util.UUID;

/** 疾病兽药目录分类。仅用于持久层，不直接作为 API 响应。 */
@TableName(value = "catalog_category", autoResultMap = true)
public class CatalogCategoryEntity {
    /** 主键ID */
    @TableId(value = "id", type = IdType.INPUT)
    private UUID id;

    /** 目录分类类别（疾病或兽药） */
    @TableField("kind")
    private String kind;

    /** 业务名称 */
    @TableField("name")
    private String name;

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }

    public String getKind() { return kind; }
    public void setKind(String kind) { this.kind = kind; }

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
}
