# F10 兽医接诊与分流

从[桌面接诊队列](../design/previews/triage.png)或[窄屏工作区](../design/previews/triage-mobile.png)进入详情。接诊列表复用本场异常查询，按 canTriage 和处理阶段筛选。管理者可以协调分派，只有获对应区域兽医授权的账号能接诊。巡检记录展示每条异常的独立进度。

## 状态与操作

[接口契约](field.openapi.yaml)中的动作均为 POST /api/v1/farms/{farm}/incidents/{id}/{action}。传当前 X-Context-Version、Idempotency-Key 和异常 rowVersion 对应的 If-Match。成功返回异常 UUID，刷新详情取得新版本。除 claim 传空对象外，每项需传 reason，最多 240 字。

| 动作 | 权限与前置条件 | 结果 |
| --- | --- | --- |
| claim | WAITING 指定兽医或当前值班候选人 | IN_TRIAGE，首次接诊时间仅写一次 |
| transfer | 指定或接诊兽医，尚未分流 | UNASSIGNED，管理者重新分派，撤销未完成的补充单 |
| request-info | IN_TRIAGE 责任兽医列明缺项 | NEEDS_INFO，保留原兽医，创建或重启 INFO 待办 |
| info-reassign | NEEDS_INFO 管理者传 memberId | 同栏有效养殖人员接替补充 |
| supplements | NEEDS_INFO 时仅 canRespond 为真的接替人或原报告人，沿用 F09 的 description 与附件参数，无需 reason | 办结 INFO，回到 IN_TRIAGE，提醒原兽医 |
| link | IN_TRIAGE 传 targetIncidentId，目标为本人负责的同场原件，接诊中、待补充或已建案 | DUPLICATE，保留原材料。禁止自指和多级链，报告人仅获原件进度 |
| open-case | IN_TRIAGE，省略 caseId 新建或从 GET /cases 选择 | IN_CASE，新建时生成病例号及首轮。关联时须对所有关联栏有权限 |
| close | IN_TRIAGE 或 REVIEW，另传 feedback 最多 500 字 | CLOSED，记录时间和反馈，复核时可维持关闭 |
| request-review | CLOSED 原报告人 | REVIEW，重启接诊待办 |
| reopen | REVIEW 责任兽医 | IN_TRIAGE，历次反馈留在处理记录 |

## 联动与冲突

- INCIDENT 的编号和截止时间贯穿分派、接诊与复核。INFO 使用相同截止时间，逾期沿用逐轮提醒。站内消息只带业务索引，打开后重新校验权限。
- V51 起，共享队列分配到人后，上一版候选兽医持该版 If-Match 再接诊，若仍在同场同栏值班，返回 412 `TRIAGE_CLAIMED` 和 `vet`（当前负责人登录名）。客户端关闭旧操作并刷新队列。该提示不授予异常详情权限。后续版本变动清除候选快照，撤班、非候选、越场及无权访问者使用错误版本均不返回负责人。
- 接诊通过事务和待办行锁串行化。失去可见性返回 404，旧版本返回 412，非法状态迁移返回 409。刷新核对后再处理。网络重试沿用原幂等键。
- 事件历史保留操作、时间、责任账号和受限说明。协调摘要不含正文。审计记录动作与状态变化。病例会诊、专业确认和方案版本属于 F11。
