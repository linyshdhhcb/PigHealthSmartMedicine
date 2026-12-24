# V2 开发交接

本页记录目前能运行的功能、验证证据和接下来的选择。每次覆盖更新相关段落，历史记录通过 `git log -p -- docs/engineering/STATUS.md` 查看。

## 当前基线

核对基准为 `v2` 的 `9c4c1a7`。开始工作时通过 `git log --oneline 9c4c1a7..HEAD` 查看之后的改动。工作区有未提交内容时也要检查差异。

| 范围 | 已有实现 | 待开发 |
| --- | --- | --- |
| 业务后端 | 九个 Maven 子模块，[健康检查](../../backend/pighealth-boot/src/main/java/com/linyi/pighealth/HealthController.java) | 登录、授权、猪场数据范围和业务接口 |
| 数据 | [V1 迁移](../../backend/pighealth-boot/src/main/resources/db/migration/V1__enable_vector.sql) 启用 vector | 业务表、索引持久化、对象存储接入 |
| 知识库 | [异步文档处理](../../backend/pighealth-knowledge/src/main/java/com/linyi/pighealth/knowledge/DocumentProcessingService.java) 生成待审核材料 | 上传、审核、版本发布、检索、回答与引用 |
| Web | [连接检测页](../../frontend/src/views/HomeView.vue) | 业务工作台和路由权限 |
| 微信小程序 | [启动页](../../miniapp/src/pages/index/index.vue) | 身份绑定、巡检和任务入口 |

## 最近一次功能验证

初始化时在 JDK 25 上通过 Maven 构建、EmbeddedIndexTest 和 DatabaseSmokeTest，Web 类型检查及生产构建、微信小程序编译通过。尚无微信真机验证记录。复现步骤见 [README](../../README.md)。这些结果仅对应初始化基线。

## 产品规划与下一项建议

[V2 产品需求](../product/PRD.md) 已形成首版文档。一个账号可加入多个猪场，按场分配多个角色及责任区。平台管理员默认无权查看场内业务正文。授权必须同时满足同一条授权的动作与数据范围。具体用例见 [角色矩阵](../product/user-roles.md)。

下一步建议按 [第一批功能 F01–F05](../product/feature-list.md) 设计账号、成员、角色范围、邀请、会话、待办和审计的数据模型与接口。对照 [B01 和 B11](../product/business-flows.md) 检查首任管理者开通、离岗撤权和交接。上述能力均未实现。

建议验收覆盖未登录、正常访问、同场无权限、跨场读取与写入被拒、退出后会话失效。新任务以用户当前要求为准。

## 更新方式

- 完成阶段性工作后更新对应行、验证结果与待办，链接到关键实现或测试。只改文案时不必刷新业务基线。
- 中途暂停时写明分支、未完成内容、失败命令、已排查原因和最小复现步骤。恢复后删除过期待办。
- 不写入密钥、真实业务数据、聊天原文、机器绝对路径或完整构建日志。
