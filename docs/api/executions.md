# F12 执行、复查与结案

[执行回填](../design/previews/care-task.png) · [窄屏详情](../design/previews/care-mobile.png) · [结案回查](../design/previews/case-closed.png) · [接口契约](field.openapi.yaml)

从[方案签发](cases.md)生成执行任务。管理者从处置任务进入未派事项，选择同栏有效养殖人员。受阻时管理者和责任兽医收到通知，管理者可协调改派剩余工作。执行内容的变更需责任兽医重新签发。管理身份只能读取协调摘要、受阻与分派原因。

## 执行

所有路径基于 /api/v1/farms/{farm}。列表 GET /care-tasks 与详情 GET /care-tasks/{id} 按当前责任和区域授权筛选。以下动作 POST 到 /care-tasks/{id}/{action}。携带上下文版本、幂等键和任务 rowVersion 对应的 If-Match。成功返回执行记录编号，核实操作返回已核实记录编号。

| 动作 | 操作者 | 参数与结果 |
| --- | --- | --- |
| assign | 管理者 | memberId、reason。派发或改派，保留已有记录 |
| start | 执行人 | 空对象，待执行变为执行中 |
| executions | 执行人 | actualTarget、occurredAt、completedItems、result，complete 为 false 表示部分完成，true 办结 |
| block | 执行人 | actualTarget、occurredAt、completedItems、reason。注明实际已做部分，未执行时明确填写 |
| terminate | 责任兽医 | reason。终止未完成任务并保留既有进度 |
| late-feedback | 执行人 | 实际对象、时间、已做部分和结果。仅旧版本或已停止任务可补传，标为待核实，不推进新任务 |
| verify | 责任兽医 | recordId、reason。核实历史反馈，核实记录与原反馈分别留存 |

执行、受阻和历史补传支持 attachmentIds，使用本场本人通过 /files 上传且尚未绑定的图片，最多六张。位置版本变化自动暂停关联执行，旧版不得恢复。412 刷新查看版本，409 核对状态与未完成事项。重试同一命令应沿用原幂等键。

## 复查

病例动作使用病例 rowVersion。管理者和报告人从异常详情查看阶段和结案摘要。责任兽医从病例进入各版任务核对历史记录。

1. 处置任务逐项完成或说明终止原因，核实旧版补传。方案草稿可用 POST /plans/{id}/discard 撤销，传 caseVersion、reason 及方案 If-Match。
2. 仅 REVIEW 待复查阶段允许记录复查。继续跟进后进入评估，须完成新处置周期才能再次复查。POST /cases/{id}/follow-ups 填写 findings、remaining、nextSteps、decision。CONTINUE 回到评估，READY 允许按当前版本结案。
3. POST /cases/{id}/close 传内部 conclusion 和对外 summary。服务端检查 Web 会话、有效责任人、当前复查及未办事项，关闭会诊与病例待办。报告人收到站内通知。
4. POST /cases/{id}/reopen 传 reason。保留病例号、旧轮次和原结论，创建新的评估待办。本轮拟定方案必须有新的专业确认。

V43 修正旧版执行尚未终止时的病例阶段。新版执行中仍显示 ACTIVE，新版完成后若有旧版暂停的任务，病例显示 PAUSED。责任兽医在[任务与复查](../design/previews/previous-plan.png)查看旧版任务，核对已执行部分，逐项说明终止原因。待核实条数来自病例详情 tasks[].pendingVerifications，核实后消减。终止任务和核实补录是两个独立动作，不能互相替代。

按 Flyway 版本顺序升级。生产回退前应先停写并备份，验证可恢复后再回到上一版应用和匹配的数据库快照。F21 已将待审、执行中及待复核处方纳入结案校验。
