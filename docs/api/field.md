# F08 健康巡检与 F09 异常上报

[启动与账号准备](../../README.md) · [接口清单](field.openapi.yaml) · [业务流程 B03–B04](../product/business-flows.md) · [消息中心](workspace.md#消息中心与审计)

## 从建计划到待接诊

1. 管理者在本场建立舍、栏、批次和入栏流水。为养殖人员和兽医分别设置有效的舍或栏授权。需要自动分流时，在「异常上报 → 兽医值班」选择兽医与起止时间。值班不会扩大兽医的原有责任区。
2. 在「健康巡检 → 新建计划」选择有存栏的栏位与批次、执行人、检查项、间隔天数和办结时限。检查项逐行填写，不超过 30 项。首次时间留空立即派发，间隔 0 为单次，1 为每天，7 为每周。时限为 1 至 10080 分钟。
3. 养殖人员从[任务列表](../design/previews/inspection.png)或消息中心进入本人任务，开始后逐项[填写巡检](../design/previews/inspection-entry.png)。所有项正常时单独完成巡检。任一项异常时须同步登记 1 至 10 条异常。巡检、异常、已上传图片的绑定、待办、通知和操作审计在同一数据库事务内完成。
4. 临时发现问题可直接进入「异常上报 → 临时上报」。数量未知选择待核实，已知数量必须为正。服务端按事发时间查询当时的存栏，超过存栏需说明差异。上报必须选择当前有存栏且有权限的位置。记录保留事发位置快照。新提交的巡检记录和异常按 batch_location 在观察或事发时刻读取正存栏，快照保留生效流水编号。stock 为当时存栏，stockEventId 仅场管理者可见，历史快照缺失时不回填。位置并发校验仍使用提交时的 location_version。
5. [异常详情](../design/previews/incident.png)展示分派状态。有效值班兽医进入待接诊队列，无人值班则由管理者协调。管理者可分派或改派给当前有相应区域授权的兽医，保留原截止时间。紧急事项同时提醒管理者。报告人和指定兽医可以追加材料，原记录保留。
6. 巡检更正仅由仍具备该责任区权限的原记录人追加，保留原因、内容与时间。暂停计划不撤回已发任务。管理者可撤销未开始的任务，或把失去执行人的任务重新分派。存栏位置版本变化后，在办任务转为 MOVED，管理者核实存栏后重新分派，原位置不再有存栏时撤销并重新建计划。

## 联调约定

所有路径均相对于 `/api/v1/farms/{farmId}`。请求需 Bearer 和 X-Context-Version。写请求使用 Idempotency-Key，已有对象变更另带 If-Match，值为双引号包围的 rowVersion。版本冲突刷新后由本人确认，禁止自动覆盖。列表当前返回授权数组。

| 入口 | 规则 |
| --- | --- |
| POST inspection-plans/{id}/revisions | 管理者用当前计划 rowVersion 提交 plan 和 reason。plan 与新建字段一致，批次和栏位不变。首次派单时间留空则承接旧版下次时间。返回新版编号 |
| inspection-plans、inspection-tasks | 计划对管理者开放。执行人必须同时匹配 WORKER 和栏位授权。每条计划固定一个目标和一套检查项，规则变化时可调整计划生成新版本。时段按猪场时区递推，以计划和时段唯一约束防重复 |
| inspection-tasks/{id}/submit | answers 顺序对应 checklist。异常明细必须匹配本任务的批次、舍、栏。返回巡检 id 和 incidentIds。GET inspection-records 可回看原记录、关联异常与追加更正 |
| incidents、incidents/{id} | 临时上报返回 201、Location 和 ETag。HIGH 代表紧急，NORMAL 代表普通。待分派为 UNASSIGNED，待接诊为 WAITING。详情和文件均按本人、指定兽医或有效值班队列重新鉴权。管理者仅凭管理身份可查协调摘要 |
| submissions/{clientEventId} | 巡检与临时上报可携带客户端事件 UUID。超时按本人和场回查，或原键原文重试。相同标识更改内容返回 409 KEY_REUSED |
| files、files/{id}/content | multipart 字段 file。JPEG、PNG，每张不超过 8 MB 和 1600 万像素，每次明细或补充最多 6 张。文件只允许本场上传人绑定一次，绑定前不提供下载，不暴露对象存储地址。下载时先核验权限，再限长读取并对照上传时的长度和 SHA-256，内容不符返回 409 DIGEST_MISMATCH，不返回损坏字节 |
| vet-shifts | 管理者设置值班区间，开始含、结束不含。候选人需同时满足有效成员、VET 角色、责任区和当前值班时间。值班资格只用于分流，不授予诊疗签发权 |

Web 草稿按登录会话、猪场、动作和记录编号存放在内存。关闭表单后可恢复，刷新、退出或会话失效时清除。恢复前重新加载可用对象并核对记录版本。图片上传失败可先交文字并标记待补。跨刷新离线存储、微信端补传属于 F20。

## 运行与验收

- 默认每 30 秒派单，配置 `pighealth.inspection.interval-ms`。每个到期计划每轮最多补一个时段。暂停后恢复从不早于恢复时间的时刻继续。自动派单审计为 INSPECTION_DISPATCH。
- 紧急和普通异常默认分别在 15、120 分钟后逾期，可配置 `pighealth.incident.urgent-minutes` 和 `pighealth.incident.normal-minutes`。复用统一待办扫描周期，按接收人与轮次去重，逾期不自动关闭。系统动作包括 FIELD_OVERDUE 与 FIELD_NEEDS_ASSIGNMENT。
- 本地开发脚本读取 Git 忽略的 deploy/.env。直接运行后端时设置 MINIO_PASSWORD，默认 MINIO_ENDPOINT 为 `http://127.0.0.1:19000`，MINIO_USER 为 pighealth，MINIO_BUCKET 为 muzhi-health。首次上传按需创建私有桶。未配置凭据时附件返回 503，文字流程仍可使用。
- 上传与业务提交分两步。已上传但尚未绑定的对象不会因业务事务回滚而删除，过期清理由可选的现场照片回收任务处理。接诊后按 [F10 兽医接诊与分流](triage.md) 处理，退回补充期间仅当前补充待办责任人可提交。
- 后端验收见 [FarmAccessTest](../../backend/pighealth-boot/src/test/java/com/linyi/pighealth/FarmAccessTest.java)。重点回归数量未知、同一时段去重、正常独立办结、异常同单提交、旧位置复核、无人值班与越权下载。

## 现场提交回执

提交巡检与临时上报时，服务端回显传入的 clientEventId、业务编号 id 和 submissionKind（INSPECTION 或 INCIDENT）。巡检同时返回 taskId 及按编号排序的 incidentIds，正常巡检为空数组。GET submissions/{clientEventId} 返回相同的回执字段，不含现场正文。回查只限原提交者在原猪场使用。除本场管理者外，巡检须仍具原栏位养殖权限，临时上报须仍在本人授权区域内。本人回执存在但已失去栏位权限返回 403，不允许重发。其他账号查询返回 404。

Web 填写巡检、临时上报时，若断网、回执缺项或服务异常，编辑器锁定原正文。点击「核对回执」，匹配后关闭表单并刷新列表。只有明确返回 404 NOT_FOUND 时才提供「按原文重试」，仍由本人点击，使用原编号及原始请求内容。Web 草稿仅保存在当前登录的页面内存中，可关闭弹窗后从相同入口恢复。请先完成核对再刷新浏览器或退出登录。任务版本变化或原位置失去权限时不会恢复旧表单，应从业务列表核对提交记录。发布顺序为先后端、再 Web 和小程序。

## 未绑定现场照片回收

V67 默认不运行清理。运维通过后端环境变量 `PIGHEALTH_UNBOUND_PHOTO_HOURS` 选择策略。0 表示关闭，开启时取 48 至 87600 的整数小时。建议先在隔离库验证 168 小时，再结合业务补传周期设定。小程序草稿有效期 24 小时，照片保留期从上传开始计算，编辑草稿不续期。启用前确认现有未绑定对象的保留要求和对象存储备份，旧照片同样适用。

- 启用后应用启动一分钟后首次扫描，此后每次结束后等五分钟。每轮最多移交 50 条并尝试回收 50 个对象。只处理 health_file 中没有关联异常、补充材料或执行记录的行，跳过正被事务占用的行。没有对象存储配置时不移交。
- 移交将现场附件行与回收任务在同一条 SQL 内切换。先成功绑定的照片不会再入队。已经移交的附件不能再绑定或凭旧上传键获取，重放上传返回 410 UPLOAD_EXPIRED，旧回执查询返回 404，须重新选择照片并使用新键。知识原件与导出文件不在范围内。
- 巡检、上报、补充或执行反馈绑定过期照片时，原上传者收到 410 UPLOAD_EXPIRED 和 expiredFileId。其他人无法通过绑定查询照片是否过期。整笔业务回滚，同批有效照片仍可绑定。Web 按图片标签的前八位编号定位，移除后可上传新图再提交。多张过期时逐张处理。
- 对象删除在移交提交后执行。失败或中断时重试间隔从 5 分钟递增至最多 6 小时。关闭开关也暂停重试，恢复后继续处理已移交的记录。回收队列保留文件编号、猪场、时间和尝试次数。removed_at 表示对象存储已确认删除请求。版本桶历史版本遵循桶生命周期，未登记进数据库的孤立对象不参与扫描。

启用前用只读查询估算待回收数量。下例按 168 小时计算。

```sql
select count(*) as eligible from health_file
where created_at <= now() - interval '168 hours'
  and incident_id is null and supplement_id is null and execution_record_id is null;

select count(*) as pending, max(attempts) as max_attempts, min(retry_at) as earliest_retry
from evidence_retirement where removed_at is null;
```

## 巡检计划改版

在 Web 的「健康巡检 → 巡检计划」选择「调整计划」。可更换有该栏位权限的执行人，修改检查项、间隔、时限、名称和首次派发时间。暂停与恢复入口在计划详情。新版本保留暂停状态和猪场时区。调整原因记录在计划详情和审计中。

- seriesId 标识整组版本，previousId 指向上一版。planRevision 是业务版本号，提交仍使用 rowVersion。新版本只影响后续派单，已派发的任务继续按原来的检查项、执行人和截止时间办理。任务和巡检记录返回原 planRevision。
- 不能更换目标批次或栏位（422 PLAN_TARGET_CHANGED）。首次派单时刻必须晚于同组所有已派时段，含已撤销的任务（409 PLAN_SLOT_ISSUED）。活动计划有已到派发时刻且尚未派发的任务时返回 409 PLAN_DISPATCH_PENDING，等待调度完成后刷新核对。已结束或并发调整返回 412。重试相同命令沿用原幂等键。

## V92 异常撤销

列表和详情的 `canWithdraw` 控制入口。在线提交 `POST /farms/{farm}/incidents/{id}/withdraw`，携带当前猪场上下文、幂等键、If-Match 和必填的 `reason`（去首尾空白后 1–240 字符）。仅本人首次接诊前的普通临时上报可撤销。无权访问返回 404，可见但非本人返回 403，原因无效返回 422，版本过期返回 412，状态冲突返回 409。冲突时重新读取详情，禁止离线自动重放。

同一事务将上报置为 WITHDRAWN、取消待办并记录 WITHDRAW 事件、通知和审计。原上报人收到 TRIAGE_WITHDRAW，待办相关人员收到 CANCELLED。重复提交同一幂等请求返回原结果。
