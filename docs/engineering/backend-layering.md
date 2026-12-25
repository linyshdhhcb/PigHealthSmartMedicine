# 后端分层重构（V2）

## 结构和边界

保留九个 Maven 子模块（七个业务模块、common、boot），不调整 HTTP 路由、数据库迁移和业务范围。每个业务模块内部建立 Controller、Service、Mapper、Entity、DTO、VO 的实际职责包；七个模块均有实际 Service 接口与 `service/impl` 实现，其他无独立契约的内部服务保留具体类，不制造空壳接口。基础设施按实际职责分类。

- `controller`：28 个真实 HTTP Controller；将提醒、失败查询、报表导出、检索实验四个原直接持久化 Controller 拆为 HTTP 适配与事务服务。
- `mapper`：44 对接口/XML，保留 619 个实际映射；原 ReminderControllerMapper 更名 ReminderMapper，SQL 和鉴权边界保持。固定查询结果采用显式 resultMap。
- `entity`：96 张 V71 业务物理表，838 个字段；每张表唯一实体，字段显式映射、中文注释，单主键显式 TableId，复合主键使用自定义 XML，避免未经授权的通用 CRUD。实体不是 API VO，禁止直接返回敏感持久化模型。
- `dto`：30 个请求模型组（65 个已有请求 record），保持原 JSON 名称；各业务模块具备真实请求模型。
- `vo`：专用查询响应投影；原知识检索、治理与模型响应 record 独立；库存、舍栏、异常附件、接诊、目录 reviewer 固定结构从 Map 升级为真实 VO。
- 各模块至少一个实际 Mapper 查询使用 Entity；库存的固定查询结果全部使用类型明确的实体、VO 或 UUID。其余需要动态投影、组合响应及尚未逐项迁移的旧 Map 不伪装成强类型，后续新增固定结构必须使用 DTO/VO。

## 依赖与事务

Controller → Service → Mapper；跨业务模块通过公开服务或授权端口，不直接跨模块 Mapper。写入事务保留在 Service 实现，原 ID、授权版本、行锁、幂等、状态约束及 PostgreSQL 特性不变。所有既有 Flyway 脚本保持字节不变。

## 验证

`ArchitectureContractTest` 使用真实 PostgreSQL 元数据核对全部业务表与字段，实现类所在包、Controller 依赖、DTO 请求及真实 Mapper resultMap；`MapperContractTest` 验证 44 个 MyBatis-Plus Mapper 与实际 XML 映射。药品库存回归增加 JSON 字段/空值/数字类型和失败无流水变化断言。以隔离数据库及独立 QA 构建为准，不将尚未重新启动的主应用视为已部署。

后续规则见 [backend/AGENTS.md](../../backend/AGENTS.md)。

### 2026-12-25 最终结果

- 全新隔离 PostgreSQL 验证 V1–V71，65/65 常规测试通过，8/8 独立并发/跨场/移动重放/存储恢复测试通过，合计 73/73，无失败、无错误、无跳过。
- 运行时核对 28 Controller、七模块 Service/Impl、96 张实体表/838 字段；44 Mapper、619 XML 映射全部绑定。静态逐项对照 619 条 SQL 和 12 个 SQL 片段，语句内容完全一致；已有迁移未修改。
- 最终代码独立打包 JAR 启动，隔离端口 18081 HTTP 健康 UP、Flyway 71 成功，停止 QA 实例后原服务仍 UP（主库 V70）。未重启主应用、未推送。
