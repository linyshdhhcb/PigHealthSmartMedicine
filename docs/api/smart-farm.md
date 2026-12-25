# 三维智慧猪场业务快照（任务03）

`GET /api/v1/farms/{farm}/smart-farm` 是 Web 猪场管理者在当前有效空间的只读聚合接口，须携带现有会话、`X-Context-Version`；被冻结、不可访问或非当前猪场返回 404，场内非管理者返回 403，过期会话 401，过期上下文 409。响应不缓存、不写业务资料。平台管理员不因平台权限而获得猪场视图。详见 [OpenAPI](smart-farm.openapi.yaml)。

- `asOf` 为 PostgreSQL 事务时间 UTC，目录、库存、异常在同一 REPEATABLE READ 快照读取，固定批量查询，无“每栏/每批次” N+1。
- `houses[].pens[]` 包含真实场舍和栏位的 UUID、编码、名称与有效启用状态；栏位有效启用要求父场舍与栏位均已启用。画面布局为系统自动示意，不代表实体测绘位置、规格或实时摄像头。
- `stocks` 从当前活跃批次的 `batch_balance` 读取；`stockCount` 是登记账面量，包含启用和停用栏位的现有记录，不额外叠加个体档案。批次计数为正库存活跃批次 ID 去重。无任何活跃批次余额记录的栏位返回 `stockCount=0, stockState=NOT_RECORDED, stocks=[]`，不是“现场核实零头”。有余额行且为零则 `RECORDED`。汇总的 `recordedPenCount` 与 `unrecordedPenCount` 必须区分。
- `incidents` 只取当前管理者可见、非重复、非已关闭的原始异常，沿用既有分诊业务阶段（包含 UNASSIGNED、WAITING、IN_TRIAGE、NEEDS_INFO、IN_CASE、REVIEW），关联当前真实栏位；来源详情仍走现有 `GET /api/v1/farms/{farm}/incidents/{id}`，不返回病历、诊疗意见、报告人、附件或描述。未知受影响头数保留 `countUnknown=true, affectedCount=null`，不猜测。
- 未提供温湿度、空气质量、设备状态、实时物联传感数据等字段；没有现场硬件时不可将普通业务数据或三维模型标为物联网或真实实时监测。刷新只重新读取业务状态。

## 验收

`SmartFarmSnapshotTest` 使用独立 PostgreSQL 合成测试场景，普通业务 API 接收入栏、出栏和转栏，证明两个已登记栏位 12/0 → 9/3、总量12不变；第三栏无任何记录且标记 NOT_RECORDED。通过真实分诊接诊、重复关联、关闭流程核对只保留一个未结束异常，同时检查场内非管理者、其他空间、冻结、未登录、过期上下文、可读详情及 no-store。无数据库迁移。
