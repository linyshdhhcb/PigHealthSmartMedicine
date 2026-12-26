# F27 药品库存（首版）

面向猪场管理者的实物台账。登录并进入当前已启用猪场后，通过 Web「药品库存」维护。平台管理员、兽医、养殖人员没有该入口或接口权限，具有其他身份不能扩大同一授权范围。微信不办理库存写入。

## 业务规则

- 已发布兽药目录作为药品身份来源。批号按原值（区分大小写）去除首尾空白后核对，同一猪场、同一药品目录条目、同一批号仅有一个台账；目录换版不会产生第二份实物库存。
- 首次入库固定目录版本、批号、计量单位和可选有效期，录入实际数量与原因。后续同批号追加入库、按该固定单位出库、录入实际盘点数量，均留下不可修改流水和余额。数量精确到三位小数，不做单位换算。有效期提示仅用于库存核对，不提供临床用药判断。
- 盘点为绝对数量，允许零库存及零差额盘点；出库需正量且不能产生负库存。处方批号只证明已观察的包装标识，不代表库存消耗、剂量或采购。旧处方不自动生成库存或扣减。
- 只允许冲销同批号最后一笔未冲销的非冲销流水，产生相反数量的新记录，原流水保留。较早记录需核对后以当前盘点或新的更正流水处理，不追写历史。
- 目录版本失效时保留原库存记录及提示，可登记实物流转，不能据此签发、批准处方或执行用药。新的批号需从当前已发布目录选择。
- 处方扣减与更正见[处方库存联动](prescription-inventory-linkage.md)。不含跨仓调拨和采购审批。

## API

前缀 /api/v1/farms/{farm}/medicine-stock；使用 Bearer、X-Context-Version，写入使用 Idempotency-Key（UUID），已有批号写入还需要 If-Match（当前 rowVersion，加双引号）。

| 方法 | 路径 | 参数或返回 |
| --- | --- | --- |
| GET | /medicines | 已发布兽药目录 ID、名称、编码、版本及依据状态 |
| GET | /lots | 当前猪场台账、余额、计量单位、有效期、目录版本、rowVersion |
| GET | /lots/{lot}/events?before=0 | 最新 100 条流水；传最早一条 version 加载更早记录 |
| POST | /lots | medicineRevisionId, lotNo, unit, expiresOn, quantity, reason；返回批号台账 UUID |
| POST | /lots/{lot}/events | kind（RECEIPT/ISSUE/COUNT/REVERSAL）、quantity、reversedEventId、reason；返回流水 UUID |

RECEIPT 和 ISSUE 的 quantity 为正数量，COUNT 为实际盘点数量（允许零）；REVERSAL 不传 quantity，仅传原流水 UUID。服务端按场、角色、Web 会话及对象重新核验；同键同输入返回原 UUID，修改输入同键拒绝；版本冲突 412，余额不足或重复批号 409，跨场对象 404，无权限 403。所有变动在同一事务内追加流水并更新台账余额。

## 验收

独立 PostgreSQL 测试库使用真实 Flyway 迁移和 MockMvc 接口。FarmAccessTest#medicineInventoryLedger 覆盖入库、幂等、身份/跨场、出库不足、精度、过期版本、盘点、冲销、历史分页和流水合计；ConcurrentClaimIT#medicineInventoryConcurrentIssue 验证两个会话同版本竞争、一笔成功一笔拒绝。用户实际体验库不自动创建库存、药品或病例样本。
## V84 批号采购与召回

管理者在本场 medicine-stock/lots/{id}/supply 使用 GET 查询有效入库流水。返回 receiptId、version、received、returned、supplier 和 reference。POST 必须提供 If-Match（库存流水版本）、Idempotency-Key 和 reason。采购补录和召回不改变流水版本，刷新时重新读取批次和采购记录。

- PURCHASE 带 receiptId、supplier（100 字以内）和 reference（80 字以内），只关联已有入库，不增加库存。
- RETURN 带 receiptId 和正数 quantity，生成关联原入库的退供出库，不超过该笔未退数量及当前余额。仅限向供应商退货。
- RECALL 仅带原因，标记该库存批次 recallReason，保留实物余额与退供能力。禁止普通收发及处方消耗，不提供撤销。旧客户端提交仍由服务端校验。
- 版本过期返回 412，重复关联或超额退供返回 409 SUPPLY_CONFLICT，召回拦截返回 409 LOT_RECALLED。
