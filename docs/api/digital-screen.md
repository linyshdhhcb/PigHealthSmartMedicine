# 智慧养殖数字大屏（任务04）

`GET /api/v1/farms/{farm}/digital-screen?days=7` 是当前猪场 Web 管理者的只读聚合接口。支持 `days=7/14/30`，默认 7。复用[智慧猪场](smart-farm.md)的服务器账面快照、空间与角色权限、事务 UTC 时间戳；相同 REPEATABLE READ 事务内固定批量查询，无逐栏/逐病例/逐药品请求。无数据库迁移，不新增外部服务或调用模型。响应 `Cache-Control: no-store`。前端按真实请求刷新，不把上次成功数据伪装成最新数据。

## 时间窗与数据口径

`window.from/to` 是当前猪场时区的连续本地日期；`start` 为首日当地00:00换算UTC，`end=asOf` 为事务时刻。所有期间指标使用 **[start,end)**；当前日期是未结束的部分日，不预填未来数据。场舍、账面存栏、活跃异常、病例阶段、防疫当前状态、库存现状是截至 asOf 的当前快照。切换周期只改变期间指标。

| 字段 | 解释及分母 |
| --- | --- |
| stock | 活跃批次的 `batch_balance` 账面量；场舍分布是实际栏位汇总；场舍 status 及 pens 明细直接复用03真实快照的 ID、编码、名称、有效启停、账面头数、登记状态及活跃异常数，不增加查询或请求。未登记栏位单独计数，不将账面0当做现场清点；不叠加个体档案。batchCount 是正库存批次去重。 |
| health | 活跃异常与03一致，非重复、非关闭业务流水；高优先级、受影响头数未知分别计数；期间上报来自 received_at（排除当前重复）；期间关闭仅计当前 CLOSED 的 closed_at，进入病例不等同于关闭。最近8条只含管理者可见摘要、真实ID、不含姓名/描述/病历。 |
| inspection | 期间内应到期的非撤销巡检任务（work_item.due_at）作为同一批次分母；已完成、按时完成使用当前任务 DONE 与关闭时间。overdue=已到期-已完成；两种比率均除以应到期数。 |
| prevention | 当前 CONFIRMED 计划数、非终态目标数、已经到期且未完成目标数；期间到期目标仅包含非草稿、非撤销且所属计划 CONFIRMED/CLOSED 的目标。targetCount/completedCount 是计划执行头次，可跨计划重复，不代表唯一动物数或免疫保护率。 |
| cases | 当前 `case_phase` 的6种业务阶段计数，openCount 排除 CLOSED；期间新建按 clinical_case.created_at，期间关闭仅统计当前轮次 closed_at 在窗口内的病例（重开不重复计当前已关闭）。不展示专业意见、处方或病例个人信息。 |
| medicine | 实际药品实物批次余额，不从处方推测。lotCount 是登记批次数，medicineCount 为药品条目去重；正余额批次单列过期（小于本地今日）、临期（今日至30日含两端）、有效期未知。byUnit 按原单位分别求和，绝不跨单位相加；movementsInPeriod 是登记流水事件数（含冲销），不代表药品用量。 |
| trend | date = 每个本地日期；非重复异常上报/当前已关闭、巡检同一到期队列 due/done/timely、病例新建/当前轮次已关闭、实际防疫执行记录 completed 头次。期间发生记录按该业务时间归日，某日无符合记录为真实 0。 |

所有完成率为 0–100 的百分数，保留两位小数；分母为0返回 `null`（不适用/无数据，不是0%）。本系统没有已接入物联网、现场传感器、实时视频或实测地理坐标，所以不提供模拟温湿度等数据。三维场舍/栏位为系统示意，非实测空间定位。

权限和现有明细路由：猪场管理者当前空间；03 `/farms/{farm}/smart-farm`；异常 `/farms/{farm}/incidents/{id}`；巡检 `/farms/{farm}/reports/inspections`；防疫 `/farms/{farm}/prevention-targets`；病例按既有授权入口（大屏不提升临床详情权限）；药品库存 `/farms/{farm}/medicine-stock/lots`。

## 验收

`DigitalScreenSnapshotTest` 在独立合成测试库创建真实普通业务库存、异常流转、病例、巡检、防疫和药品出入库；为覆盖过去到期/当前闭环状态，只在隔离fixture调整指定日期/闭环字段。测试拒权、空场、窗口长度/零序列、未知和单位隔离；不对真实临床资料复核或生成业务记录。
