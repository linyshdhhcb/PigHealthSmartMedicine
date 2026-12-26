# 处方实际执行与药品库存联动（06 / V75）

## 实际扣减与历史边界

- 原处方复核、实际执行、释放等业务权限和状态机不变。只有授权执行者在已独立复核、现行有效且未阻断的处方执行 `POST /api/v1/farms/{farm}/prescriptions/{id}/execute` 时产生自动出库。开方、审批、计划、阻断和释放不扣库存。
- `GET /api/v1/farms/{farm}/prescriptions/{id}/stock-options` 只提供当前可执行任务对应药品版本的本场库存批次，非全场库存。返回 `inventoryRequired, legacyUntrackedAllowed, lots`；lots包含 id、medicineRevisionId、lotNo、unit、balance、expiresOn、rowVersion、expiryStatus（VALID/EXPIRING/EXPIRED/UNKNOWN）、usable、correctionAvailable（普通执行为 null）。实际正余额、已登记效期且未过期才可自动扣减。未知效期不是可用库存。
- 执行原请求字段不变，新增 `consumptions:[{medicineRevisionId,stockLotId,quantity,unit,lotVersion}]`。实际数量必须由执行人登记，不能自动从文字剂量、旧包装批号、计划量、猪头数推断。支持一药多批、多药多批，必须逐处方药品版本至少一条，批次不重，单位精确匹配，正数且最多三位小数；以本场当地日期拒绝过期及未知效期。跨猪场库存ID不可见。
- 旧 `lots` 是包装观察，不代表用量；保留旧记录和请求摘要。V75前的处方标记 inventory_required=false，仅这类未执行处方在没有消耗明细时允许显式填写 `legacyUntrackedReason`（1–240字），且生成不可变未跟踪动作。V75起的新处方强制真实库存明细；旧已成功命令仍可原样回放收据，不会重新扣减；旧未完成离线请求缺消耗明细必须人工核对，禁止自动补量。
- 同一执行事务保存实际执行事件、库存核算动作、逐批实际 ISSUE 流水、余额、包材标识、状态、工作项和幂等收据。库存批次按ID顺序加锁；不足、过期、未知期、版本冲突任一失败全部回滚。重复同 Idempotency-Key 请求只返回原收据，不重复扣减。
- 常见错误：STOCK_REQUIRED/INVALID_STOCK_ALLOCATION（422）、STOCK_INSUFFICIENT/STOCK_EXPIRED/STOCK_EXPIRY_UNKNOWN（409）、STOCK_VERSION_MISMATCH（412）、跨场不存在（404）；原处方权限、版本、状态冲突仍按既有契约。

## 经理库存核算与更正

`GET /medicine-stock/prescriptions/{id}/source` 仅当前Web猪场管理者，返回处方及真实执行事件 ID、最新核算动作 ID、模式、当前有效消耗明细、动作历史和该处方药品可选库存。无临床诊断、建议、病例个人信息，不授予管理者临床处方详情权限。模式 TRACKED/LEGACY_UNTRACKED/HISTORICAL_UNTRACKED 分别表示真实扣减/显式老处方未跟踪/迁移前历史执行无结构化消费。
`POST /medicine-stock/prescriptions/{id}/corrections`（同一 farm 路径）要求当前 TRACKED 模式、expectedSourceId=最新动作 ID、原因、覆盖原药品版本的实际 consumptions 及 Idempotency-Key。原有效扣减追加关联 REVERSAL 后重新登记实际 ISSUE，并形成同一核算动作。source.lots.balance 是当下实物账面，correctionAvailable 为该批余额加本处方将冲销的有效量；纠正后仍不能负余额。账本与实际给药事实分离：保留原执行，不撤销临床事实、不修改执行时间/药品行；不存在孤立返还自动扣减的普通手工 REVERSAL；手工出库/物理盘点仍保留独立流水，不能修改已有处方来源。
原库存事件接口新增 sourceType（MANUAL/PRESCRIPTION/PRESCRIPTION_CORRECTION）、prescriptionId、sourceId。关联处方详情中的 EXECUTE 事件保留原包材并展示初次实际 consumptions（批号、版本、数量、单位、库存流水ID）、inventoryMode、legacyUntrackedReason、inventoryCorrectionCount；更正后的当前有效消耗由经理库存源摘要追溯。原执行历史不改写。

未知效期的库存，经理可在物理核实后 `PUT /medicine-stock/lots/{lot}/expiry` 填写 expiresOn、reason，If-Match=批次账本版本并带 Idempotency-Key。仅允许原效期为 null 的一次明确确认，不制造库存事件或改变数量；已知日期不能随意改写，原因和动作审计留痕。

## 阈值与统计

经理 `GET /medicine-stock/overview?days=7|14|30` 返回 asOf、按猪场时区的连续日期窗口、summary、groups、alerts、trend。余额只按药品目录条目 **与原计量单位** 汇总；正余额且已登记未过期量为 usableBalance，过期/未知期限分别告警，不跨单位混加。临期是当地今日至30日含两端。缺货是可用量=0，低库存是 0<可用量≤配置阈值；未配置 minimumBalance=null，阈值0是有效配置，正余额时无低库存告警。阈值可在无批次时建立，缺货仍反映真实可用量0。
`PUT /medicine-stock/thresholds` {medicineEntryId,unit,minimumBalance}，If-Match=thresholdVersion（无配置行0，新建返回ID）及Idempotency-Key；null明示禁用，非负数字最多三位小数，版本冲突412。阈值只影响告警，不自动补货或推荐治疗。
trend按日和各独立单位返回 received、issued（包含处方ISSUE）、prescriptionIssued（issued子集）、reversed/adjustment/netChange（带符号净值）。原库存及大屏数据仍为账面业务数据，不模拟传感器或医疗剂量建议。

## 批次与当前版处方可用量

管理者可在药品汇总页为没有批次的药品与单位设置首次阈值。已有分组须按原版本调整。停用只关闭低库存提示，可用量为零时仍显示缺货。召回批次禁用普通入库、出库，保留盘点、查账和合规退供。

usableBalance 继续按未召回、效期明确且未过期的实物汇总，用于预警。新增 prescriptionBalance 还要求库存所指药品版本处于发布状态且依据有效。具体执行仍要求与本次处方药品版本严格对应。历史批次保留原值，不做自动换版。
