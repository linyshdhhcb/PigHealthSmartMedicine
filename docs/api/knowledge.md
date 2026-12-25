# F13 知识库与文档入库

[公共库预览](../design/previews/knowledge.png) · [质量报告](../design/previews/quality.png) · [分块定位](../design/previews/knowledge-mobile.png) · [接口契约](knowledge.openapi.yaml)

平台管理员在平台空间维护公共库，管理者在当前猪场维护本场私有库。两端均从工作区的「知识库」进入。发布后受众可选全部授权角色或仅兽医。管理权限不随受众扩大，处理完成的资料默认待复核。

Web 资料登记支持上传原件与在线撰写；在线正文作为 UTF-8 Markdown 原件调用同一上传/版本登记接口，不跳过解析、复核或发布。清洗正文保留 Markdown 源文定位，另提供排版阅读。

## 登记和核对

1. 新建知识库，填写本空间内唯一的库编码、名称和受众。每份资料使用稳定来源标识。上传新版时沿用原标识。单个文件最多 8 MiB，支持格式由当前空间 GET /knowledge-formats 返回，不在前端重复硬编码。只提交文件内容，服务端生成存储键。
2. 上传成功后以 fileId 创建来源版本。当前处理配置固定为 JDocIndex 0.1.1 默认配置和文件类型。同库、同来源、同字节摘要和同配置复用任务，修改标题不会单独产生版本。切换场后不得复用其他空间的文件编号。
3. 队列中的任务会自动领取。查看入库详情可在线预览或单独下载原件，对照清洗正文、分块、原始 UTF-16 位置与 PDF 页码。质量报告包含警告、解析器、分块数及报告摘要。无页码的文本资料仍需核实原件。
4. 网关或存储故障、超时和任务中断可从失败详情重新处理。新尝试保留历史。校验不通过需检查原件后提交修正版本。当前实现不向未审核材料提供检索入口。

## 运行边界

- 使用已有 MinIO 连接配置。独立桶由 KNOWLEDGE_BUCKET 指定，默认 muzhi-knowledge。原件按空间和文件号存储。清洗正文、分块、清单与质量报告以任务号分隔，原件下载重新鉴权并校验摘要。
- 全局排队上限 16，超限返回 429。执行器拒绝时回退 30 秒。独立调度线程在短事务内领取任务并调用单线程文档处理器，解析超时 240 秒，租约 6 分钟。超时后不再登记该次结果，进程重启后过期租约标记 WORKER_LOST，供管理员重试。
- 校验原件与产物摘要、报告与清单的解析指纹、分块数、序号、文本摘要、向量输入摘要以及清洗正文坐标。单个导入产物最大 16 MiB，每份最多 10000 个分块。导入和任务成功同事务提交。数据库只登记成功的完整产物。失败后未引用的对象需安排清理。
- V19 在 V18 基础上新增表。回退前停掉领取和上传，保留数据库与存储快照。切勿删除共用数据卷。
- 隔离测试环境中设置 PIGHEALTH_DB_TEST 和 PIGHEALTH_INGEST_TEST 为 true，配置独立 PostgreSQL 与 MinIO，执行 Maven clean verify。测试会向对象存储写入合成文件。已验证本节列出的合成样本实际入库与分块流程，仍未验证扫描件 OCR、复杂文档的完整排版或生产负载。

## 支持的入库格式（V74）

平台管理员和猪场管理者使用各自空间的 `GET /api/v1/platform/knowledge-formats` / `GET /api/v1/farms/{farm}/knowledge-formats` 获取权威清单，响应 `{maxBytes,formats:[{extension,label,contentType,previewMode}]}`。原件上限 8 MiB。JDocIndex 0.1.1 默认配置实际处理下列格式，校验原件摘要、清洗正文、质量报告、分块与引用范围后进入待复核，不自动发布。

| 格式 | 原件在线预览方式 |
| --- | --- |
| PDF | PDF 页渲染（带文本层样本已验证） |
| MD、TXT、LOG | Markdown 安全排版或 UTF-8 普通文本 |
| CSV、TSV | 原始文本表格，不计算公式 |
| HTML、HTM、JSON、XML、YAML | UTF-8 原始源码/纯文本，不执行脚本或解析为活动页面 |
| DOCX、XLSX、PPTX | 原始 OOXML 的文档/工作表/幻灯片内容，不保证原版式完全一致 |
| EPUB、ODT、RTF | 原始容器或 RTF 的结构化内容，不保证完整排版 |

拒绝扩展名与文件结构不符的内容、超限文件、异常 UTF-8、无效 JSON/XML/YAML/CSV、压缩包路径穿越/重名/加密/符号链接/宏和嵌入对象/OOXML 外部关系。压缩容器至多 1024 个成员、单成员解压至多 16 MiB、总解压至多 64 MiB，单成员解压比限制 250（小于 16 KiB 宽容阈值）；禁止 DTD 与外部实体。部分包含复杂外链、嵌入对象或旧编码的文档须转换为受支持的安全格式后提交。旧版 DOC、XLS、PPT、图片 OCR、EML 及其他未验收类型暂不开放。验证失败返回 415（`INVALID_DOCUMENT` 或 `ARCHIVE_LIMIT`），原件空白/超过 8 MiB 返回 422（`DOCUMENT_SIZE`）。

原件下载仍为附件形式，`preview=true&encoding=base64` 返回授权校验后的无损原件（contentType、sha256、data）；XML/HTML 等原始二进制预览响应固定为 text/plain，Office/电子书以安全二进制传输，禁止作为同源活动页面嵌入。专业复核仍需核对原件、质量报告与分块。格式契约与 V74 数据库约束一致。

## 原件在线预览

平台/猪场 `GET /knowledge-files/{id}/content` 和独立复核 `GET /review-assignments/{id}/original` 均保留原权限、存储摘要校验与审计。默认不带参数为原有 `application/octet-stream` + attachment 下载；`?preview=true` 按已登记类型返回 PDF、惰性 text/plain 或 application/octet-stream 原字节，**无 Content-Disposition**，避免 Chrome 将 fetch 误判为下载。显式 `?preview=true&encoding=base64` 可取得 JSON {contentType,sha256,data}（data 为无损 Base64，体积约增 1/3，需要时使用）。响应均 no-store/nosniff 与 CSP sandbox。前端不把接口 URL交给 iframe 或第三方服务；调用统一已认证 store，使用本地 Blob，Markdown 受限渲染，PDF 本地 PDF.js 单页画布分页/缩放，不执行文档 JS 或外链。关闭和身份范围变更即清理 Blob/渲染任务。详见 [原件预览验收](../engineering/attachment-preview.md)。

## 专业复核与发布

1. 管理者从入库详情指派其他兽医，使用 revisionVersion。复核人不得为提交人或指派人。公共任务归个人，私有任务归当前场。重新指派、到期或授权失效后，原任务不再允许读取材料或提交决定。
2. 兽医从待办进入复核，在材料详情内在线预览原件（或单独下载），核对报告和分块。决定请求携带任务 rowVersion、报告摘要和清单摘要，给出通过或退回理由。退回后可重派，内容修订应提交新版本。
3. 管理者在通过复核的版本上输入检索词和应命中的分块。界面序号从 1 开始，接口 expectedOrdinal 从 0 开始。抽检请求携带 revisionVersion。默认仅关键词，可选择同域已启用的[嵌入模型](models.md)。选择后模型服务将接收分块输入与查询。每次生成独立构建，最新一次失败时不可发布，不影响当前线上内容。
4. 使用 sourceVersion 和预期在线构建 expectedActiveBuildId 切换版本。首次发布时预期值为空。归档版本必须重新指派、通过复核和抽检，再执行回退。撤回当前版本不自动恢复历史版。整个来源撤回覆盖在线、归档和待复核等已处理版本。
5. 抽检接口省略 revisionId 时仅查询当前域已发布版本，使用关键词匹配，直接读取生效指针，不使用缓存。来源历史保留原因、操作者、时间和构建变化。接口见 [OpenAPI](knowledge.openapi.yaml)。

## 已发布资料重建索引

V47 起，平台管理员或本场管理者可从入库详情的「复核与发布」对同一份已发布正文重新抽检。[窄屏预览](../design/previews/reindex.png)展示由关键词切换到猪场嵌入模型的场景。模型选择区分公共、猪场和病例用途。每个来源仅有一个线上构建，模型版本不同的查询无法共享向量，仍可使用关键词。更换聊天或重排配置无需重建索引。

1. 选择构建方式并抽检。抽检同步调用嵌入服务，期间线上查询仍读取旧构建。失败不会更换线上指针。详情中的 activeEmbeddingId 和 candidateEmbeddingId 分别标识当前与候选的模型版本，有构建且模型编号为空时表示仅关键词。
2. 填写原因并确认切换。POST sources/{id}/reindex 使用来源版本、当前构建编号和最新通过抽检的候选编号，重新核对复核决议、分块、模型可用性。冲突后刷新页面，不自动覆盖。
3. 切换仅递增来源可见版本并追加 REINDEX 事件，保留原资料版本、复核和历史引用。要恢复旧配置需重新抽检后切换。正文发生变化仍须上传新版再复核。同步抽检期间同一来源的其他写操作可能需要等待。

验证入口为 FarmAccessTest.publishedReindex，使用合成文档和本地模拟嵌入服务。

## 已许可语料批量登记

可从已下载资料清单分级登记真实原件。运行 `python scripts/import-knowledge.py --dry-run` 先确认资料 SHA-256、许可与路径，再执行 `python scripts/import-knowledge.py --login demo_admin --in-flight 6`（Python 3 / requests，仅本机 18080，需授权平台管理员凭据）。脚本对每条来源和摘要使用稳定幂等键，重复运行安全，选用合规候选原件，未核实许可及 ND 不进入处理流程。非商业资料单独入库；批量登记不是专业通过，不发送外部模型，不发布。入库详情中仍需检查解析风险并由独立兽医复核。见 [资料目录](../pig-health-knowledge/README.md)。
