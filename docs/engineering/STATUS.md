# V2 开发交接

本页记录目前能运行的功能、验证证据和接下来的选择。每次覆盖更新相关段落，历史记录通过 `git log -p -- docs/engineering/STATUS.md` 查看。

## 当前基线

核对基准为 `v2` 的 `449ef9d`。开始工作时通过 `git log --oneline 449ef9d..HEAD` 查看之后的改动。工作区有未提交内容时也要检查差异。

| 范围 | 已有实现 | 待开发 |
| --- | --- | --- |
| 业务后端 | [账号认证、平台与场内授权、管理交接、舍栏批次及存栏流水](../api/workspace.md) | 通用待办、业务交接、巡检和诊疗 |
| 数据 | [Flyway V1–V6](../../backend/pighealth-boot/src/main/resources/db/migration) | 分离数据库角色、行级策略、索引持久化、对象存储 |
| 知识库 | [异步文档处理](../../backend/pighealth-knowledge/src/main/java/com/linyi/pighealth/knowledge/DocumentProcessingService.java) 生成待审核材料 | 上传、审核、版本发布、检索、回答与引用 |
| Web | [真实工作区](../../frontend/src/views/WorkspaceView.vue)、[四角色演示](../design/ui-ux.md)、[图标](../design/icons.md) | 工作台指标和巡检、诊疗等模块仍为演示 |
| 微信小程序 | [启动页](../../miniapp/src/pages/index/index.vue) | 身份绑定、巡检和任务入口 |

## 最近一次功能验证

在独立 PostgreSQL 测试库启用 PIGHEALTH_DB_TEST，JDK 25 执行 clean verify 通过 6 项，跳过 0 项。见 [FarmAccessTest](../../backend/pighealth-boot/src/test/java/com/linyi/pighealth/FarmAccessTest.java)。独立 HTTP 请求验证无效目标回滚、上下文过期、冻结恢复、账号停用。Web 类型检查和生产构建通过，仍有大分包提示。Chromium 走查账号创建、激活、开场、接受邀请、建舍建栏、批次入栏和退出，检查 390 与 1366 px 宽度及登录键盘焦点、错误反馈。未验证并发压测、微信真机和真实 RAG。

初始化时在 JDK 25 上通过 Maven 构建、EmbeddedIndexTest 和 DatabaseSmokeTest，Web 类型检查及生产构建、微信小程序编译通过。尚无微信真机验证记录。复现步骤见 [README](../../README.md)。这些结果仅对应初始化基线。

## 产品规划与下一项建议

[V2 产品需求](../product/PRD.md) 已形成首版文档。一个账号可加入多个猪场，按场分配多个角色及责任区。平台管理员默认无权查看场内业务正文。授权必须同时满足同一条授权的动作与数据范围。具体用例见 [角色矩阵](../product/user-roles.md)。

技术设计已覆盖 [系统边界](../architecture/system-design.md)、[数据库设计](../database/database-design.md)、[接口契约](../api/api-design.md) 和 [RAG 架构](../architecture/rag-design.md)。设计阶段用合成 TXT 核对了 JDocIndex 0.1.1 分块字段，在隔离 PostgreSQL 17 实例的最小测试表上验证了四个索引示例和唯一性冲突。完整建表迁移、行级策略、多端接口、模型检索与质量评估仍未实现。

下一步对照 [B01 和 B11](../product/business-flows.md) 补齐审计前后快照、统一待办、消息与业务交接，再接入巡检和异常。新增动作按同一条角色和范围校验，不能直接沿用基础目录的可见区域并集。

建议验收覆盖未登录、正常访问、同场无权限、跨场读取与写入被拒、退出后会话失效。新任务以用户当前要求为准。

## 更新方式

- 完成阶段性工作后更新对应行、验证结果与待办，链接到关键实现或测试。只改文案时不必刷新业务基线。
- 中途暂停时写明分支、未完成内容、失败命令、已排查原因和最小复现步骤。恢复后删除过期待办。
- 不写入密钥、真实业务数据、聊天原文、机器绝对路径或完整构建日志。
