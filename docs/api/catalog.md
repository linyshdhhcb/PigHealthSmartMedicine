# F15 公共目录

[OpenAPI](catalog.openapi.yaml) · [Web 详情示例](../design/previews/catalog.png)使用合成培训数据。平台管理疾病、兽药两种目录。猪场内的养殖员、兽医和管理者按分类、名称、别名或编码查询，详情展示发布时绑定的原文分块、版本和页码或正文位置。

概述、注意事项由 Web 可视化编辑并保存为受限 Markdown，Web 和小程序安全排版阅读；原 2000/1000 字符上限、资料来源及复核发布不变。相关处方中的注意事项仅只读显示。

## 接口与顺序

通用前缀 /api/v1。写操作沿用幂等键与上下文版本。

|方法与路径|用途|
|---|---|
|GET /platform/catalog-evidence?query=关键词|查找公开库面向全员的已发布分块，最多 30 条|
|GET /platform/catalog-reviewers|选择其他有效兽医|
|GET /platform/catalog-entries|管理端版本列表和复核结果|
|POST /platform/catalog-entries|新建条目并指派，返回目录版本 ID|
|POST /platform/catalog-entries/{entryId}/revisions|相同种类与编码创建新版，If-Match 使用最近的 revision。替换待审或待发布版，保留线上版|
|GET /catalog-reviews|本人未过期且仍获授权的任务|
|POST /catalog-reviews/{id}/decisions|If-Match 使用 rowVersion，提交 decision 为 APPROVE 或 RETURN，附 reason|
|POST /platform/catalog-revisions/{id}/publish 或 withdraw|If-Match 使用 rowVersion，附 reason|
|GET /farms/{farm}/diseases 或 medicines|当前已发布版本列表，客户端分类与筛选。路径追加 /{id} 打开详情并记录审计|

提交示例中的 UUID 需替换成接口返回值。expiresAt 使用未来时间。

```json
{
  "kind": "DISEASE", "code": "TRAIN01", "category": "培训资料",
  "title": "培训示例", "aliases": "示例", "summary": "合成材料",
  "cautions": "仅用于流程测试", "reviewerId": "<兽医 UUID>",
  "expiresAt": "2030-01-01T00:00:00Z",
  "evidence": [{"buildId": "<公开构建 UUID>", "chunkId": "<原文分块 UUID>"}]
}
```

兽药使用 MEDICINE。每版绑定 1 至 10 个分块。过期、复核人授权失效或材料失效时需提交新版。发布时锁定并重新核对来源。任一引用的构建不再生效，猪场读取结果 valid 为 false，隐藏摘要、别名、注意事项和依据。即使源文档回退到同一版本，新构建也须重新核对。撤回目录本身后详情返回 404。

## 验证

V24 迁移依赖 V23。使用与[文档入库](knowledge.md)相同的隔离 PostgreSQL 和 MinIO 设置执行 FarmAccessTest 的 catalogPublication 和 privatePublication，覆盖文档发布、复核权限、跨目录访问拒绝和依据撤回。
