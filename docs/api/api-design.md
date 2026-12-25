# HTTP API 与流式事件契约

面向 Web、小程序与后端联调。依据 [角色矩阵](../product/user-roles.md)、[菜单结构](../product/menu-structure.md) 和 [数据模型](../database/database-design.md)。下文是目标契约清单。当前可调用接口及差异见[身份与猪场工作区](workspace.md)，连通性检查使用 `GET /api/health`。

## 1. 请求和响应

- 业务前缀 `/api/v1`。表中的 P 表示 `/api/v1/platform`，F 表示 `/api/v1/farms/{farmId}`，其余以 / 开头的路径相对业务前缀。花括号参数为路径变量。公共目录通过 F 下的授权视图读取。
- JSON 使用 UTF-8、camelCase、字符串 UUID、大写枚举。时刻为带偏移量的 ISO 8601，服务端默认返回 UTC。统计请求以猪场时区解释本地日期，回显实际起止时刻。精确小数传十进制字符串并携带单位。PATCH 仅更新显式字段，null 仅能清空声明为可空的字段。
- 客户端携带 `Authorization: Bearer <opaque-token>`，凭据禁止放入 URL。Web 内存持有访问令牌，并在当前标签页 sessionStorage 中保留同一访问令牌及服务端固定到期时间供刷新恢复；不使用 localStorage、不保存密码或权限数据。恢复时首先 GET /me，由服务端重新验证身份和空间权限。小程序使用平台受控存储并在解绑或退出时清除。匿名入口限登录、验证激活、找回密码及健康检查，使用限流和无账号枚举提示。
- 服务端返回 X-Request-Id。成功直接返回资源，创建用 201 和 Location，异步受理用 202 和状态地址，成功无正文用 204。错误统一为 application/problem+json。服务端给出稳定 code 和 requestId，客户端不解析错误文案。
- 先校验会话、空间和范围，再判断版本与冲突。无权对象和不存在对象统一 404。已知模块无动作权限用 403。成员冻结后禁止访问历史下载和流式重连。平台管理员不得通过 P 路径读取私有知识正文。
- 列表默认 limit=20，上限 100。cursor 为不透明游标，绑定身份、范围版本、筛选和排序。时间倒序再按 id 倒序，同页条件一致。切场或条件改变后重置游标。总数只在需要时按相同权限计算。

```json
{
  "items": [
    {"id":"00000000-0000-4000-8000-000000000021","status":"WAITING","rowVersion":4}
  ],
  "nextCursor":null,
  "hasMore":false
}
```

## 2. 写入、重试与并发

1. 创建、提交、派单、审批、发布、采纳等有副作用的命令携带 Idempotency-Key，使用每次逻辑操作新生成的 UUID。登录和一次性令牌按会话或挑战机制单独防重。服务端按空间、账号、动作和键唯一，摘要覆盖规范化路径、对象与请求体。
2. 重试先核对现有访问权限，再查回执。相同摘要且已完成时返回原资源编号与按当前权限重新生成的结果，不重复执行。处理中返回 202 和重试位置。键相同但内容不同返回 409。移动端另传 clientEventId，切场不得重发旧草稿。
3. 已有资源的状态转换和编辑携带 `If-Match: "4"`，对应单资源 GET 的强 ETag 和 rowVersion。成功后返回新版本。相同成功请求的回执判断先于旧版本拒绝，避免超时重放被误判为失败。新操作须使用新键和当前版本。
4. `GET F/submissions/{clientEventId}` 仅查本人提交结果。找不到回执时使用原请求和原键重试。任务版本失效时允许通过独立反馈接口补记既有事实，不允许将旧执行写到新任务。
5. 可重试范围为网络中断、429 和可恢复 5xx，遵循 Retry-After 并限制次数。401 重新登录，403/404 清理失权缓存，409/412 拉取最新状态并交用户确认，禁止自动覆盖。认证授权和校验失败不消费业务幂等键。

| HTTP | 稳定错误码示例 | 处理 |
| --- | --- | --- |
| 400 / 422 | INVALID_REQUEST / DOMAIN_VALIDATION | 格式错误或跨字段规则不满足，返回安全的字段提示 |
| 401 / 403 / 404 | SESSION_EXPIRED / ACTION_FORBIDDEN / NOT_FOUND | 重新认证、隐藏操作或结束对象访问 |
| 409 | ALREADY_CLAIMED、KEY_REUSED、SELF_REVIEW、PLAN_SUPERSEDED、CONTEXT_CHANGED | 重新加载任务，职责冲突需另选合资格人 |
| 412 / 428 | VERSION_MISMATCH / VERSION_REQUIRED | 刷新 ETag 或补齐前置条件 |
| 413 / 415 | FILE_TOO_LARGE / MEDIA_UNSUPPORTED | 拒绝不合规上传，不进入解析 |
| 429 / 503 | RATE_LIMITED / DEPENDENCY_UNAVAILABLE | 限时重试，队列已受理的任务只轮询状态 |
| 500 | INTERNAL_ERROR | 提供追踪号，不泄露具体 SQL、文件路径或堆栈 |

```json
{
  "type":"about:blank",
  "title":"Conflict",
  "status":409,
  "code":"ALREADY_CLAIMED",
  "detail":"该异常已被接手，请刷新待办。",
  "requestId":"req-demo-01"
}
```

## 3. 第一批接口（F01–F05）

已接入的待办、通知、审计及日常任务扩展见 [OpenAPI](inbox.openapi.yaml) 与[使用说明](workspace.md#消息中心与审计)。审计列表已从固定数组改为游标分页对象。

下表的动作由服务端映射到许可代码，不能接受客户端提交的权限清单。邀请和重置令牌仅在正文传递。登录成功可处于尚未选场状态。

| 方法与路径 | 请求要点 | 结果和权限 |
| --- | --- | --- |
| POST /auth/sessions | login、password、deviceKey | 访问令牌、到期时间和会话标识。停用拒绝 |
| POST /auth/challenges、POST /auth/password-resets | purpose、身份凭据或一次性 challenge、newPassword | 一次性验证，重置成功撤销旧会话 |
| GET /me、GET /me/sessions | 当前身份 | 仅本人可见空间、活动上下文、能力、设备摘要，不返回令牌 |
| PUT /me/context | spaceId 和当前上下文版本 | 核验成员后更新本设备上下文，返回 contextVersion 与能力。之后空间请求携带 X-Context-Version |
| DELETE /me/sessions/{id} | 本人设备编号 | 撤销指定会话，重复退出无新副作用 |
| POST /me/wechat-bindings、DELETE /me/wechat-bindings/{id} | 已验证站内会话和一次性微信凭据 | F20 首次绑定，后续 POST /auth/wechat-sessions 通过临时凭据换取站内会话 |
| POST P/accounts、POST P/accounts/{id}/disable、POST P/accounts/{id}/enable | 平台账号管理动作、原因 | 停用立即撤权，恢复不复活旧会话 |
| POST P/admin-grants、POST P/admin-grants/{id}/revoke | targetAccountId 或授权编号 | 核验平台管理员身份并保护最后一人 |
| GET/POST P/farms、POST P/farms/{id}/activate | code、name、timezone、首任邀请目标 | 筹备场登记。首任受邀人接受时自动启用，activate 只用于校验完备后的补偿 |
| POST P/farms/{id}/freeze、POST P/farms/{id}/restore | reason | 平台管理员，恢复前核对负责人和待办 |
| POST F/invitations、POST F/invitations/{id}/revoke | targetIdentity、bindings、expiresAt | 场管理者邀请普通成员或撤销。拒绝本人提权 |
| POST /invitations/accept、POST /invitations/decline | invitationToken、已验证的目标身份 | 不要求先入场。未激活账号先完成挑战绑定。只允许目标本人操作 |
| GET F/members、PUT F/members/{id}/grants | 有效期及完整角色范围对 | 管理者更新他人普通授权。空区域无区域权限。不得提交平台角色 |
| POST F/members/{id}/suspend、POST F/members/{id}/remove | reason、handoverId? | 立即撤权，未完成项进入交接 |
| POST F/handovers、POST F/handovers/{id}/accept、POST P/handovers/{id}/confirm | 目标人、事项、原因 | 普通项由接收人确认，场管理者交接须平台核验，紧急重指定由平台发起 |
| GET F/work-items、GET F/notifications、PUT F/notifications/{id}/read | status、dueBefore、cursor | 本人或授权队列。已读不办结。平台待办和消息使用 P 下同名路径 |
| GET F/audit-events、GET P/audit-events | actor、action、from、to、cursor | 场管理者或平台管理员按各自空间查看脱敏事件 |

**授权请求示例**。同一账号具有全场管理权限和一舍兽医权限，后者只能在一舍生效。通过专门交接流程授予的管理角色不可由普通授权接口变更。以下是 GET /me 的活动空间响应片段。

```json
{
  "contextVersion":8,
  "farmId":"00000000-0000-4000-8000-000000000010",
  "bindings":[
    {"role":"FARM_MANAGER","scope":{"kind":"ALL"}},
    {"role":"VET","scope":{"kind":"AREA","houseIds":["00000000-0000-4000-8000-000000000012"]}}
  ]
}
```

## 4. 现场与诊疗命令

已接入的 F08、F09 见[现场业务说明](field.md)与 [OpenAPI](field.openapi.yaml)。[F10 接诊与分流](triage.md)已接入病例首轮，后续见 [F11 病例与方案](cases.md)、[F12 执行与复查](executions.md)。

F 下资源默认提供授权列表和详情 GET。变更状态使用下列显式命令，禁止通用接口直接改 status、owner 或签发人。复数路径中的 id 始终为前一个资源编号。

| 功能 | 代表性 F 路径 | 关键语义 |
| --- | --- | --- |
| F06、F07 | POST /houses、/pens、/batches、/stock-events、/batches/{id}/archive | 管理者操作。流转含来源、目标、数量、时刻、相关余额版本与原因，整体成功或失败 |
| F08 | POST /inspection-plans、/inspection-plans/{id}/pause、/inspection-tasks/{id}/submit | 巡检记录与 incidents 数组共同提交。异常结果至少一项。更正走 /inspection-records/{id}/corrections |
| F09 | POST /incidents、/incidents/{id}/assign、/incidents/{id}/supplements | 可独立上报。返回编号、状态、待办和版本。接收人必须仍有对应资格 |
| F10 | POST /incidents/{id}/claim、/request-info、/link、/open-case、/close | 后四项均为同一异常的动作后缀。已有归属不重复创建，拒绝循环判重 |
| F11 | POST /cases/{id}/consultations、/notes、/plans | 受邀人只可追加意见。草稿和正式记录分开 |
| F11、F12 | POST /plans/{id}/sign、/pause、/supersede | 责任兽医。核对病例、方案和位置版本，签发与任务登记原子提交 |
| F12 | POST /care-tasks/{id}/assign、/executions、/block、/late-feedback | 实际完成、部分完成与待核实反馈分开。旧版补传不改变当前任务 |
| F12 | POST /cases/{id}/follow-ups、/close、/reopen | 正式结案与签发仅开放给 Web 授权会话。校验服务端会话渠道，不采信自报终端 |
| F19 | GET /dashboard、/reports/inspections、/reports/incidents | 先过滤数据再统计，摘要返回区间、时区、样本量、同条件明细链接 |
| F21–F23 | POST /prescriptions/{id}/submit、/prescriptions/{id}/reviews、/prevention-plans、/animals | P1，异人复核后才可派发用药任务，个体转移引用存栏事件 |

**临时异常示例**。POST F/incidents 带 Idempotency-Key 和 X-Context-Version。下例明确区分数量未知与零。服务端推导报告人和接收时间。

```json
{
  "clientEventId":"00000000-0000-4000-8000-000000000101",
  "houseId":"00000000-0000-4000-8000-000000000012",
  "penId":"00000000-0000-4000-8000-000000000013",
  "batchId":"00000000-0000-4000-8000-000000000014",
  "occurredAt":"2026-12-24T08:30:00+08:00",
  "countUnknown":true,
  "affectedCount":null,
  "priority":"HIGH",
  "description":"现场观察有异常，数量待核实。",
  "attachmentIds":[]
}
```

响应示例为 201，ETag 取 rowVersion。首次接诊者用此版本提交 claim。另一请求若已失去可见性返回 404，版本变化返回 412，状态冲突返回 409。

```json
{"id":"00000000-0000-4000-8000-000000000021","status":"WAITING","rowVersion":1,"receivedAt":"2026-12-24T00:31:12Z"}
```

## 5. 文件、知识与 AI

| 功能 | 路径 | 结果及限制 |
| --- | --- | --- |
| F09、F13 | POST F/files、GET F/files/{id}/content | 现场附件走原路径。知识原件使用 files?knowledge=true 与 knowledge-files/{id}/content，公共管理前缀为 P。见[入库说明](knowledge.md)及[知识接口](knowledge.openapi.yaml) |
| F13 | POST F/knowledge-bases、POST F/knowledge-bases/{id}/revisions | fileId、sourceKey、title。配置由服务端确定，可见范围沿用知识库。202 返回 revisionId、jobId、statusUrl |
| F13、F14 | GET F/index-jobs/{id}、POST F/index-jobs/{id}/retry | 返回阶段、尝试号、错误类别与可重试标志。禁止接收本机路径 |
| F14 | POST F/revisions/{id}/review-assignments、POST /review-assignments/{id}/decisions | 管理者指派。指定兽医按任务读取 GET /review-assignments/{id}/materials，提交决定需回传清单和报告摘要 |
| F14 | POST F/sources/{id}/publish、/withdraw、/rollback | 指定候选版本、预期当前构建和原因。发布返回 202，只有状态为生效才对外可检索 |
| F14、F15 | POST F/retrieval-tests、GET F/diseases、GET F/medicines | 管理者抽检限授权库，普通成员仅查已发布目录 |
| F16 | GET/POST P/model-profiles、POST P/model-profiles/{id}/disable | 仅返回密钥引用状态、版本与允许数据类型。平台调用记录不含私有输入输出 |
| F17 | POST F/conversations、POST F/conversations/{id}/answers | 仅本人，用户问题、可选业务对象及模式。202 返回 runId、messageId、事件地址 |
| F17 | GET F/answer-runs/{id}、GET F/answer-runs/{id}/events、POST F/answer-runs/{id}/cancel | 查询、接收 SSE、幂等停止。断线不自动重新发起模型请求 |
| F17 | GET F/messages/{id}/citations/{key} | 按消息与证据双重核权，返回版本、原文位置和可访问摘要。撤权时隐藏相关输出 |
| F18 | POST F/cases/{id}/adoptions | messageId、selectedEvidence、editedText、确认意图及 If-Match。校验本人完整回答与目标病例一致，仅追加受控病例记录 |
| F24–F26 | POST F/evaluations、POST F/exports、PUT F/notification-preferences | P1，使用隔离评估集，下载时再校验，提醒允许退订 |

公共库管理将 F 的知识库、任务、检索测试和来源管理路径换为 P。公共目录维护使用 P/catalog-entries 及其 revisions 子资源。复核人的跨空间入口只解析已指派的单一版本，不授予管理接口权限。

### 回答事件流

先创建运行，再用携带授权头的流式 GET 消费 text/event-stream。Web 使用可设置请求头的流读取方式。微信端对分块解码能力做真机验证，无法连续读取时轮询运行结果。事件由服务端按运行编号递增排序。

```text
id: 1
event: started
data: {"status":"RUNNING"}

id: 2
event: evidence
data: {"key":"K1","revision":3,"locator":{"blockOrdinal":0}}

id: 3
event: delta
data: {"text":"依据已授权资料 [K1]"}

id: 4
event: completed
data: {"status":"COMPLETED","citationKeys":["K1"]}
```

每次运行最多一个终态。completed、cancelled、failed、refused 分别表示已完成、已停止、失败和证据不足等拒答。错误事件只含安全错误码。流开始后的故障不能再改变 HTTP 状态。重连时校验 Last-Event-ID 与当前权限，重复编号丢弃，超出保留窗口时重新拉取授权后的消息快照。已撤权不重放。终态与证据落库后才能发送完成事件。前端把流式片段标为未确认，禁止从中断或拒答结果直接采纳。

## 6. 契约测试

首批为未认证、冻结、越权对象、切场旧标签页、邀请双击、同键异文、并发签发、旧版补传、模型中断与引用撤回建立正反例。用同一组请求验证 Web 与小程序行为。每新增接口同步维护 OpenAPI、枚举与错误案例。兼容性增加字段时客户端应忽略未知可选项，遇到未知状态禁用推进动作。删除字段、改变授权含义或改变资源语义时显式升级版本。
