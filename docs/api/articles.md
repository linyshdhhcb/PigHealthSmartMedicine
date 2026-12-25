# F29 健康科普文章

平台文章面向已授权猪场用户，独立于疾病与兽药专业目录、文档知识库与 RAG 检索。文章不会自动参与模型问答，不替代责任兽医诊断或处方。

## 角色与生命周期

- 平台管理员（Web 平台空间）：新建、编辑草稿/撤回文章、发布、撤回、归档、恢复草稿，查看全部状态。归档是逻辑保留而非物理删除。
- 养殖人员、兽医、猪场管理者：在当前有效授权猪场阅读已发布文章，不可查看草稿、撤回/归档文章或写入。
- 发布前要求标题、分类、摘要、正文、来源完整；正文采用可视化富文本编辑并保存为受限 Markdown 文本，允许受控的文章图片引用，原始 HTML 不解析；旧纯文本兼容。发布后正文不可直接修改，先撤回再编辑并重新发布。发布、撤回、归档、恢复均要求原因，进入审计。
- Web 和小程序均可按角色阅读；封面与正文图片扩展详见 [07 科普图片与阅读契约](article-images.md)。暂不包含评论、点赞或 RAG 入库。正文编辑规则见 [信息录入控件与富文本](../design/rich-text.md)。

## 接口

所有请求前缀 `/api/v1`，携带 Bearer 及当前 X-Context-Version；写入携带 Idempotency-Key，编辑及每次状态迁移另带 If-Match（rowVersion）。

| 方法和路径 | 说明 |
| --- | --- |
| GET /platform/articles | query、category、status、page（默认1）、size（默认20，最大100），默认排除归档；返回 items、total |
| GET /platform/articles/{id} | 详情，包含正文 |
| POST /platform/articles | title、category、summary、body、source；201 返回 UUID |
| PUT /platform/articles/{id} | 编辑草稿或已撤回文章 |
| POST /platform/articles/{id}/publish | 发布草稿或撤回内容 |
| POST /platform/articles/{id}/withdraw | 撤回已发布文章 |
| POST /platform/articles/{id}/archive | 归档草稿或已撤回文章 |
| POST /platform/articles/{id}/restore | 已归档恢复为草稿 |
| GET /farms/{farmId}/articles | 仅已发布，query、category、page、size |
| GET /farms/{farmId}/articles/{id} | 仅已发布正文，其他状态返回 404 |

状态转换传 reason（1–240 字）。状态非法返回 409 ARTICLE_STATE，版本冲突返回 409 VERSION_MISMATCH，未授权 403 或 404。列表不返回正文、创建人/修改人内部账号 ID。分类为疾病防控、饲养管理、生物安全、营养健康、兽医科普、其他。

## 持久化

[V72 迁移](../../backend/pighealth-boot/src/main/resources/db/migration/V72__health_articles.sql) 新增 `health_article` 一表 13 字段，全部含中文注释。创建人、更新人引用 account；时间戳服务端维护；row_version 从 1 开始，每次编辑/状态变化加一。状态、字段长度、发布时间由数据库约束。分页只读取摘要，详情按角色和状态查询。使用 HealthArticleMapper.java / XML、实体、请求 DTO、响应 VO、Service、Controller；不读取 RAG 表，不写入索引。V72时共97张业务表、851字段；V76新增图片表、封面字段，详见专项契约。
