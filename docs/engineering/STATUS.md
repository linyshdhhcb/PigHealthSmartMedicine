# V2 开发交接

本页记录目前能运行的功能、验证证据和接下来的选择。每次覆盖更新相关段落，历史记录通过 `git log -p -- docs/engineering/STATUS.md` 查看。

## 当前基线

F22 [防疫计划与执行](../api/prevention.md) 已接入多栏计划、按栏派发、部分完成与改期、漏执行、撤权暂停和关联处方核对。V34 隔离库 clean verify 26 项通过，无跳过。Web 编译通过，仍有大分包提示。合成数据检查 390 px 窄屏、剩余头数不可改写及浅深色图标。小程序生产构建和 16 项测试通过，真实设备弱网与跨角色并发仍需联测。

F21 [处方与用药复核](../api/prescriptions.md) 已接入病例、药品资料、独立复核、专属待办、执行、限制解除与暂停。V31 隔离 PostgreSQL、MinIO 全量 clean verify 24 项通过。Web 生产构建通过，有大分包提示，合成数据核对桌面与 390 px 窄屏复核。微信生产构建与 15 项测试通过，未做真机执行验收。

F20 [微信现场端](../api/wechat.md) 已接入身份、待办通知、巡检、上报、接诊、病例、执行、弱网队列与知识助手。V28 隔离库 clean verify 24 项通过，小程序 14 项测试和两端构建通过。微信开发者工具已看到登录页，未做真实换码或真机验收。

F19 [角色工作台与明细](../api/dashboard.md) 已设为 Web 默认入口。隔离数据库与对象存储 clean verify 23 项通过。已核对巡检到期边界、零样本、首次接诊、待复查、跨角色和越权场舍。Web 构建通过，仍有大分包提示。浏览器用合成响应验证平台、猪场、明细和窄屏布局。

F18 [业务快照及病例辅助](../api/answers.md) 已接入智能问答、病例和通知。V27 隔离库 clean verify 共 23 项通过，无跳过。Web 构建通过，仍有分包提醒。测试覆盖统计、跨角色拒绝、病例版本、引用勾选、采纳不签发、来源撤回与责任兽医通知。模型使用本地模拟服务。Chromium 用模拟数据验证确认按钮、引用展开、草稿和 390 px 宽度。

F17 [个人资料问答](../api/answers.md) Web 和后端已接入，V26 在隔离数据库与 MinIO 上完成 clean verify，22 项测试通过，无跳过。Web 构建通过，仍有大分包提示。上游为非流式兼容接口，校验后分段发送 SSE。三类模型使用本地模拟服务，浏览器使用模拟事件，尚未做真实服务质量评估。

F15 [公共目录](../api/catalog.md) 已接入 Web 与个人复核待办。V24 在隔离库迁移成功，公共目录与私有文档发布集成测试通过，Web 构建通过。Chromium 使用模拟响应验证原文定位和来源失效提示，已检查窄屏宽度与图标。

F14 和 F16 配置管理已接入 Web。隔离库迁移至 V23，21 项后端测试通过。补充的旧版重审回退和撤回测试单独通过。模型协议使用本地模拟 HTTP 服务测试，未调用商业模型。Web 构建通过，仍有大分包提示。Chromium 使用模拟接口核对配置复制、候选抽检成功与失败后的发布按钮。参见[发布流程](../api/knowledge.md)、[模型配置](../api/models.md)和[配置预览](../design/previews/model-settings.png)。线上抽检仍为关键词检索，问答入口另行使用授权混合检索。

F13 在独立 PostgreSQL 与 MinIO 上通过 19 项后端测试，Web 构建通过。Chromium 验证公共库入库、质量报告与窄屏定位。私有库验证 Markdown、双页文本 PDF、版本复用和原件下载权限。详见[入库说明](../api/knowledge.md)。

F12 已在独立 PostgreSQL 数据库通过 17 项后端测试，Web 类型检查和构建通过。Chromium 跑通执行回填、复查、结案，预览见[操作说明](../api/executions.md)。F13 期间已补测真实 MinIO 附件上传、执行人与责任兽医回读、管理者拒绝访问，微信端尚未接入。

F11 在隔离 PostgreSQL 上通过 16 项后端测试与 Web 构建。Chromium 跑通人工确认、拟定与签发，已检查 390 和 1366 px 预览。小程序病例页待接入。

F10 在独立 PostgreSQL 库通过 14 项后端测试。两名值班兽医并发接诊仅一人成功。Chromium 验证兽医退回补充、报告人待办跳转与缺项展示，检查 1366 和 390 px 布局。Web 构建通过，仍有大分包提醒。

核对基准为 `v2` 的 `c2d22dc`。开始工作时通过 `git log --oneline c2d22dc..HEAD` 查看之后的改动。工作区有未提交内容时也要检查差异。

| 范围 | 已有实现 | 待开发 |
| --- | --- | --- |
| 业务后端 | [身份、交接、存栏、统一待办与站内通知](../api/workspace.md)、[审计与消息 API](../api/inbox.openapi.yaml)、[巡检与异常上报](../api/field.md)、[接诊分流与立案](../api/triage.md)、[病例与方案](../api/cases.md)、[执行与结案](../api/executions.md) | 专项处方复核 |
| 数据 | [Flyway V1–V19](../../backend/pighealth-boot/src/main/resources/db/migration) | 分离数据库角色、行级策略、索引持久化、未绑定附件清理 |
| 知识库 | [异步文档处理](../../backend/pighealth-knowledge/src/main/java/com/linyi/pighealth/knowledge/DocumentProcessingService.java) 生成待审核材料、[公共和私有文档库](../api/knowledge.md) | 审核、版本发布、检索、回答与引用 |
| Web | [真实工作区](../../frontend/src/views/WorkspaceView.vue)、[四角色演示](../design/ui-ux.md)、[图标](../design/icons.md) | 知识审核发布与模型接入 |
| 微信小程序 | [现场端](../../miniapp/src/pages/index/index.vue) | 真机与跨端验收 |

## 最近一次功能验证

在独立 PostgreSQL 测试库启用 PIGHEALTH_DB_TEST，JDK 25 执行 clean verify 通过 11 项，跳过 0 项。见 [FarmAccessTest](../../backend/pighealth-boot/src/test/java/com/linyi/pighealth/FarmAccessTest.java)。HTTP 与 MinIO 实测图片上传回读、无权下载、失败回滚、同键重试和存栏变更复核。定时任务扫描 6 条到期计划及 3 条逾期异常，复查未重复派单或提醒。Chromium 覆盖建计划、开始任务、草稿恢复、联合提交、回查图片和待办跳转，检查 390 和 1366 px 布局。Web 类型检查及生产构建通过，仍有大分包提醒。未跑微信真机、并发压测。

初始化时在 JDK 25 上通过 Maven 构建、EmbeddedIndexTest 和 DatabaseSmokeTest，Web 类型检查及生产构建、微信小程序编译通过。尚无微信真机验证记录。复现步骤见 [README](../../README.md)。这些结果仅对应初始化基线。

## 产品规划与下一项建议

[V2 产品需求](../product/PRD.md) 已形成首版文档。一个账号可加入多个猪场，按场分配多个角色及责任区。平台管理员默认无权查看场内业务正文。授权必须同时满足同一条授权的动作与数据范围。具体用例见 [角色矩阵](../product/user-roles.md)。

技术设计已覆盖 [系统边界](../architecture/system-design.md)、[数据库设计](../database/database-design.md)、[接口契约](../api/api-design.md) 和 [RAG 架构](../architecture/rag-design.md)。设计阶段用合成 TXT 核对了 JDocIndex 0.1.1 分块字段，在隔离 PostgreSQL 17 实例的最小测试表上验证了四个索引示例和唯一性冲突。迁移已覆盖到 V27，多端联调和检索质量评估待完成。

F23 [个体档案](../api/animals.md) 已接入存栏流水、病例和小程序查询。V35 隔离库 clean verify 27 项通过，Web 构建通过（大分包提示仍在），合成数据已检查窄屏历史和浅深色图标。小程序 16 项测试及生产构建通过，真实设备并发待联测。

F24 [检索实验与评估](../api/experiments.md) 已接入平台与场内知识库，支持单标注问题集、三路比较和引用抽检。V36 隔离库 clean verify 27 项通过，无跳过。Web 构建通过，仍提示大分包。合成数据检查报告与 390 px 宽度，真实模型质量待独立评估。

F25 [趋势与授权导出](../api/exports.md) 已接入工作台、平台授权和脱敏审计。V38 隔离库与 MinIO clean verify 28 项通过，无跳过，覆盖撤权再授权、冻结恢复、到期与清理。Web 构建通过，仍提示大分包。合成数据核对单日场舍下钻和 390 px 下载页。已模拟读取对象后撤权，拒绝返回文件。多连接并发撤权与存储故障恢复待压测。

F26 [外部提醒](../api/reminders.md) 已接入组织网关、账号订阅、投递前核权、退订、租约回收与人工重试。V40 隔离库 clean verify 29 项通过，无跳过。回环 HTTP 网关验证最小请求、退订、已读、失权及重试。Web 构建通过，仍有大分包提示。合成页面验证重试与退订，390 px 宽度无提醒区溢出。小程序生产构建与 16 项测试通过。未联调真实组织网关、微信推送或真机。

下一步按 PRD 第六节复核跨场、并发、撤权与知识来源场景。F20 已接入消息跳转和图片回查，仍需真实设备联测。

建议验收覆盖未登录、正常访问、同场无权限、跨场读取与写入被拒、退出后会话失效。新任务以用户当前要求为准。

## 更新方式

- 完成阶段性工作后更新对应行、验证结果与待办，链接到关键实现或测试。只改文案时不必刷新业务基线。
- 中途暂停时写明分支、未完成内容、失败命令、已排查原因和最小复现步骤。恢复后删除过期待办。
- 不写入密钥、真实业务数据、聊天原文、机器绝对路径或完整构建日志。
