# 身份与猪场工作区

本页记录 Web 已接通的接口。[完整目标契约](api-design.md)包括后续模块。运行环境与首个管理员配置见 [README](../../README.md)。

## 从空库开场

1. 平台管理员进入「账号管理」创建普通账号，把一次性验证码通过受控渠道交给本人。验证码 30 分钟有效，重新签发会替换旧码。本人在登录页点击「激活账号 / 忘记密码」设置密码。重置后所有旧设备失效。
2. 平台管理员进入「猪场管理」登记唯一编码、名称、时区和首任管理者账号。将入场邀请码交给该账号本人。有效期 48 小时，可在筹备状态重发。验证码与邀请码都只在签发时显示。
3. 首任管理者登录，打开「处理邀请」接受任命。顶部选择已启用的猪场，依次建舍、建栏、建批次。批次初始存栏为零，在「分栏存栏」录入入栏数量与原因。
4. 管理者从「成员与分工」邀请已登记的普通账号。每条授权选择角色和舍或栏，未选区域时该条授权没有区域数据。舍级包含下属栏。可以添加多条，调整时完整替换，旧记录保留撤销时间。暂停后可重新授权，退场后需重新邀请。
5. 「管理交接」由管理者发起，接任人在自己的交接列表接受，平台复核后才生效。管理者账号被停用时场冻结，平台可指定已激活的接任人，经接受和确认后手动恢复。平台冻结时撤销场内待接受邀请。手动冻结和管理者账号停用导致的冻结均取消未完成的场内问答与外部提醒，解析任务标记为 FARM_FROZEN 并记录失败审计。已发出的外部请求无法撤回。恢复后保留原待办，重新核验当前权限，旧问答及提醒不自动重放，场管理者可手动重试解析。确认交接时，未结清的管理队列待办进入新通知轮次，截止时间保持不变。接任人可继续核查历史更正申请。已派给个人的巡检和诊疗任务保持原分工。紧急接任发生在冻结期间时，场内消息保留到恢复后查看，不为这些消息排队发送外部提醒。
6. 平台对已激活的账号授予或撤销平台管理权，禁止自行撤权。权限变更撤销目标账号原设备会话。平台身份不自带任何猪场权限。

## 兽医任职核验

V52 起，管理者先在本场核实受邀人的任职、责任范围及有效期，再在「邀请成员」「调整授权」或「重新授权」中勾选确认。更换账号、调整角色、区域或期限都需要重新确认。此操作记录管理者的核验声明，不接入外部资质数据库，不上传证件。仅在其他猪场任职不产生本场权限。

- POST 邀请及 PUT 授权只要 bindings 中有 VET，就必须提交顶层布尔值 `vetVerified: true`。未确认返回 422 `VET_VERIFICATION_REQUIRED`。不得自邀或修改自己的授权。服务器按当前管理者、数据库时间记录核验，接受人不能代填。审计动作 `VET_VERIFIED_INVITE` 关联邀请，`VET_VERIFIED_GRANT` 关联成员。
- GET 成员和待接受邀请新增 vetStatus，成员还返回 grantDetails（当前未撤销授权的 JSON 数组字符串）。调整授权时回填原有舍栏、角色和截止时间，确认后整组替换。任职过期后仍要重新授权。
- 升级前先盘点在办病例、会诊和复核任务。没有核验记录的旧兽医授权显示「待核验」，原范围仍可查看，专业权限暂停。管理者在「成员与分工」逐人核对并调整授权。同账号的养殖人员和管理者授权仍按原有范围生效。管理者本人需要新增或恢复兽医身份时须先交接管理权限，由另一位管理者独立核验。旧的待接受兽医邀请显示「须重邀」，撤销后重新核验并发出邀请。值班队列和已分派任务需核对交接情况。

## 接口速查

前缀 `/api/v1`，P 代表 `/platform`，F 代表 `/farms/{farmId}`。脚本与小程序保留 Bearer 认证（`POST /auth/sessions` 返回 accessToken、sessionId、expiresAt；微信专用登录契约保持不变）。Web 使用以下独立 Cookie 契约，服务端只存随机凭据摘要，固定有效期 8 小时，登录、使用、切场及刷新不会滑动续期。Web 的 `GET /me` 返回当前 user.sessionId、contextVersion、expiresAt 以及实际空间、授权；不从浏览器缓存恢复角色和权限。

- `POST /auth/web-sessions` 接收 JSON login/password/deviceKey，新建 8 小时会话、返回 sessionId/expiresAt，**不返回 accessToken**。Set-Cookie 仅限定当前宿主（无 Domain）、HttpOnly、SameSite=Strict、Path=/api/v1、Max-Age 为实际剩余有效秒数；回环 HTTP 开发环境除外，HTTPS 必须 Secure。成功登录后撤销原 Cookie 对应会话；失败登录不改 Cookie。
- Cookie 认证要求 `X-PigHealth-Web: 1` 和已确认的同源浏览器来源；写操作（含登录、退出与 multipart）必须有完全匹配的 Origin，非同源 Sec-Fetch-Site 明确拒绝。GET /me 可无会话 ID 以恢复；其余 Cookie 业务请求必须带 `X-Web-Session-Id`（仅非秘密会话标识）及原权限流程所需 `X-Context-Version`。会话/空间陈旧时 409 SESSION_CHANGED/CONTEXT_CHANGED，客户端只重新核验、不重放写操作；显式 Bearer 无效时不得退回 Cookie。事件流也符合该契约。
- 浏览器 Tab/窗口及同一浏览器配置文件内的重开共享固定有效期 Cookie；各 Tab 从服务端读取真实身份，BroadcastChannel 只发送状态变更通知，不传令牌；聚焦、恢复前台、回退缓存恢复与本地期限到达重新核验。网络失败显示重试且隐藏未经核验业务，异步响应所有权失效后不得更新新账号/空间。原 tab 的 sessionStorage 凭据只清除，不迁移；升级后重新登录一次。
- `DELETE /auth/web-sessions/current` 退出本浏览器，撤销服务端会话并 Set-Cookie Max-Age=0；已过期/撤销/缺失时幂等。有效 Cookie 的显式退出请求必须携带当前 `X-Web-Session-Id`，缺失或不符返回 409 SESSION_CHANGED，不撤销会话或清理 Cookie。凭据验证成功的重新登录仍可替换旧会话。浏览器支持 Web Locks 时串行化跨标签登录/退出；其他设备撤销、账户禁用、密码重置及到期依旧由数据库校验。Cookie 当前设备也可经 DELETE /me/sessions/{id} 撤销。
- 部署 Web 和 /api 使用同源 HTTPS，反向代理应保留正常 Host/Origin，禁止对不可信来源开启带凭据 CORS；TLS 在可信反向代理终止时，服务端显式设置 `PIGHEALTH_WEB_ORIGIN=https://实际公开宿主[:端口]`（仅 origin，无路径），不依据客户端 X-Forwarded-* 推断可信来源。开发 Vite 代理保持 Host，默认转发到 127.0.0.1:18080，可用 PIGHEALTH_DEV_API_PORT 切换隔离测试端口；HTTP 仅允许 localhost、127.0.0.1 或 ::1。

平台与场内请求沿用上下文版本，每次切换后使用最新值，访问其他场时服务端返回 404。

| 入口 | 请求或结果 |
| --- | --- |
| POST /auth/web-sessions、/auth/sessions、/auth/password-resets | login、password、deviceKey 或 challenge、newPassword |
| GET /me、PUT /me/context | 返回 user、spaces、bindings。切换传 spaceId 和 contextVersion，传 null 回个人或平台空间 |
| DELETE /auth/web-sessions/current、GET /me/sessions、DELETE /me/sessions/{id} | 本人设备及退出。当前设备编号见 user.sessionId |
| GET/POST P/accounts、POST P/accounts/{id}/challenge、/enable、/disable | 创建传 login，其他操作传 reason。挑战码在 challenge 字段 |
| POST P/admin-grants、P/admin-grants/{grantId}/revoke | 授予传 targetAccountId，两者均传 reason 及目标账号版本 |
| GET/POST P/farms、POST P/farms/{id}/invitation、/freeze、/restore | 登记传 code、name、timezone、targetIdentity。重邀传 targetIdentity。冻结恢复传 reason |
| GET/POST F/invitations、POST F/invitations/{id}/revoke | 邀请传 targetIdentity、bindings 和可选 validTo。涉及兽医须传 vetVerified。签发结果 challenge 为邀请码 |
| POST /invitations/accept、/invitations/decline | invitationToken，核对目标本人、时效和场状态 |
| GET F/members、PUT F/members/{id}/grants、POST F/members/{id}/suspend、/remove | bindings 数组每项含 role（WORKER 或 VET），houseId 和 penId 最多一个非空。暂停与移除需原因 |
| POST F/handovers、P/farms/{id}/handovers | 普通交接与紧急接任传 targetIdentity、reason |
| GET /me/handovers、P/handovers | 本人接受用 POST /me/handovers/{id}/accept，平台复核用 POST P/handovers/{id}/confirm，对应列表下均有 cancel |
| GET F/directory | 返回授权范围内的 houses、pens、batches、balances。空区域不返回场内记录 |
| POST F/houses、F/pens、F/batches | 传 code，舍栏还需 name，栏还需 houseId。舍栏支持 POST 子路径 /{id}/enable 和 /{id}/disable，批次支持 /{id}/archive |
| GET/POST F/stock-events | 最近 200 条分录。提交正整数 count、reason、source 和 target。位置为 batchId、penId、version，首次写入位置用 0。只给目标为入栏，只给来源为出栏，两者都有时可转栏或跨批次拆并 |
| GET P/audit-events、F/audit-events | 按空间分页查看操作、对象、结果、原因、请求编号和变更快照 |

状态变更及存栏命令携带 UUID 格式的 `Idempotency-Key`。有 rowVersion 的既有对象变更带 `If-Match: "1"` 等版本头。余额版本冲突返回 412，应刷新后重新确认。场内写入通过场行锁串行化，转出、转入、明细、回执在一个事务内完成。禁止负存栏、停用有存栏的栏位、停用有可用栏位的舍和归档非空批次。

## 存栏轨迹

V94 起，场管理者登记变动时可追加 `occurredAt`（含偏移量的现场时间，不晚于当前时间）。未填写时留空。服务器以 `happenedAt` 记账，原位置区间、余额和巡检快照均不按补录的发生时间重排。只有出栏支持 `exitCategory`，可用 DEATH（死亡）、CULL（淘汰）、SALE（销售）、OTHER（其他）。未登记或历史未知由查询归入 UNKNOWN，不从原因文本推断。

- `GET F/stock-events/page?limit=30&cursor={eventId}` 以记账时间和事件编号倒序分页，首次请求省略 cursor。limit 为 1 至 100 个完整事件，转栏的两行始终在同一页。响应含 items 和 nextCursor。
- `GET F/stock-events/page?eventId={eventId}` 可从批次轨迹定位整单，不能同时传 cursor。仅本场管理者可用，其他场流水返回 404。更正入口沿用原事件版本校验和历史核查规则。
- 首次查询与按编号定位附带 exits，各分类的 heads 为本场累计出栏头数，按原出栏事件最新更正数量统计。冲销为零，不重复计算更正事件。分类占比以全部分类含未知的净出栏量为分母，合计为零时不展示百分比。续页保留首页汇总，刷新可重新读取。

场管理者在「猪群批次」打开「存栏轨迹」，已归档批次也能查询。Web 用设备时区展示，点击「查看此时全部栏位」携带原始 UTC 微秒时间，避免同秒内多次变动被合并。

- `GET F/batches/{id}/locations?limit=30&cursor={eventId}` 按事件倒序，limit 为 1 至 100，首次请求省略 cursor。响应含 items、nextCursor。每笔流水的本批次所有分录在同一页，转栏时可出现两行。清栏后仍保留零余额分录。peerBatch 和 peerPen 标识另一端，correctsId 指向被更正的事件。
- `GET F/batches/{id}/locations?at=2026-01-02T03:04:05.123456Z` 返回指定时刻该批次全部正存栏位置，不分页。不得传未来时间或同时传 cursor。count 是分录生效后的存栏，delta 是该次变动量。fromAt 包含在区间内，toAt 不包含，空值表示没有后续分录。空数组表示当时没有存栏。
- 历史查询以服务端流水生效时间为准。调整在更正事件生效时反映，不反写原区间。跨场或无此批次返回 404，同场非管理者返回 403。

## 历史更正核查

Web 场管理者在盘点更正遇到 STOCK_HISTORY_CONFLICT 后，勾选「已有后续记录，申请历史核查」，再次确认头数和原因。提交与结案均要求幂等键及版本头。

- `POST F/stock-events/{id}/reviews` 使用原事件版本，提交 count 与 reason。仅允许尚未归档、有效变动非零且存在历史冲突的原流水。一个事件只允许一份待核查申请，重复新建返回 REVIEW_PENDING。申请保存初始快照，创建场管理队列待办 STOCK_REVIEW 和消息，未结案时阻止相关批次归档。
- `GET F/stock-reviews` 按待核查优先、申请时间倒序返回。initial、snapshot 是 JSON 字符串，分别表示申请时和当前（已结案时为结案时）各端的存栏、版本、相关任务或流水的类别、编号与状态。核查范围覆盖关联位置，列表不代表这些记录均因本次差异受影响。
- `POST F/stock-reviews/{id}/resolve` 使用申请的 rowVersion，提交 status、reason 和列表原样返回的 snapshot。VERIFIED 表示已核实差异，DISMISSED 表示驳回。现场快照或申请版本变化返回 412，须刷新重核。结案记录责任人和意见，同时完成待办。核查允许当前场管理者本人完成，未引入独立审批角色。
- 两种结论都不自动调整存栏或耳标。实际变化需按当前栏位版本另行登记，保留后续事实。

## 批次归档

场管理者在「猪群批次」选择归档。先用 `GET F/batches/{id}/blockers` 查看未结清事项。返回数组，每项含 kind、id、login、queue，个人和队列字段可为空。STOCK 使用栏位编号，PLAN、TASK、INCIDENT、CASE、RX、PREVENTION 分别返回巡检计划、巡检任务、异常、病例、处方和防疫计划的编号。清单不包含诊疗正文。核查期间可手动刷新。

`POST F/batches/{id}/archive` 提交 reason、版本头和幂等键。服务端在场行锁内重新检查。尚有存栏返回 409 STOCK_REMAINS，仍有活动巡检计划、未完成巡检（含转栏待核查）、待处理异常、未结病例或未结清的处方和防疫计划返回 409 BATCH_PENDING。暂停计划不会取消已有任务。归档成功时将该批次已暂停的巡检计划改为已结束，保留历史。

## 存栏盘点更正

场管理者在 Web 的「存栏流水」选择原事件任一分录，输入实际变动总头数及原因，核对来源、去向和耳标后确认。整笔填 0 表示冲销。流水的 delta 和 balance 保留当时变动和结余，原事件的 effectiveCount 为目前有效的绝对变动头数，更正行的 effectiveCount 为该次调整后的变动头数。

- `POST F/stock-events/{id}/corrections` 传 `{"count":3,"reason":"现场复点"}`，If-Match 使用原事件的 rowVersion。重复请求沿用同一幂等键。成功返回新流水编号。更正行的 correctsId 指向原事件，不能对更正行直接更正。
- 按最新有效量计算差额。转栏或拆并两端一并加减，位置版本递增，原始分录不变。调整后不能少于原事件涉及的耳标数量。整笔冲销转栏、拆并、出栏时按原流水恢复个体位置，保留既往位置区间。完全冲销后原事件不允许再次调整，原路径也不再作为临床和防疫转栏候选依据。
- 后续流水、依赖该位置的已记录巡检、异常或执行等事实阻止直接更正，返回 STOCK_HISTORY_CONFLICT。版本冲突返回 412，已冲销或未改变数量返回 STOCK_ALREADY_CORRECTED。不能通过更正使存栏变负、丢失在栏个体或重新写入停用栏位、归档批次。
- 差额按更正时间生效。只处理指定事件，不回写历史观察时间或自动重放已暂停的任务。审计可追溯原事件编号、序号、操作人、原因与各栏新结余。

## 消息中心与审计

顶栏显示当前空间未办结数与未读数，页面可见时每 30 秒刷新计数。进入[消息中心](../design/previews/work-items.png)切换待办和通知。在猪场或平台内可选择个人收件箱。打开通知会标记本人已读，重复操作保留首次已读时间。详情重新检查权限，失权返回 404。

| 空间 | 来源与办理规则 |
| --- | --- |
| /me | 本人入场邀请、接任确认。入场仍需单独提供邀请码，通知不包含凭据。接受、拒绝、撤销或过期由来源状态驱动 |
| /platform | 已被接任人接受的管理交接进入平台复核队列。每位管理员分别收到通知，一人处理后队列同步结束 |
| /farms/{farmId} | 管理者可看全场、分派、改派和取消日常任务。负责人须为有效成员且一条养殖人员或兽医授权覆盖该栏位。本人填写办理结果后办结 |

管理者从「分派任务」选择成员、角色和栏位，设置未来期限。紧急任务同步提醒管理者。改派需填写原因，保留原期限并增加轮次。旧负责人失去任务与旧通知的访问权。暂停、撤权或停用后无人负责的任务进入待改派队列。超时不自动办结。后台默认每 60 秒扫描，逾期日常任务按轮次提醒负责人和管理者。配置项为 `pighealth.inbox.interval-ms`。通知与业务写入在同一事务中提交，唯一键覆盖事项、接收人、事件和轮次。扫描事务失败后下一轮重试。

以下路径见 [OpenAPI](inbox.openapi.yaml)。列表返回 items、nextCursor、hasMore，limit 默认 20、最大 100。沿用当前空间和筛选条件翻页。切场或筛选变化后重新查询第一页。

- 三个空间都提供 GET /inbox-counts、/work-items、/notifications、列表下的 /{id} 详情及 PUT /notifications/{id}/read。可按 status、dueBefore 过滤。UNASSIGNED 表示待改派，PENDING 包括待办理与待改派，OVERDUE 仅含已过期仍可办理的事项。
- 场内 GET /duty-candidates 返回有效组合。POST /work-items 提交 title、memberId、role、penId、priority 和 dueAt。POST /work-items/{id}/reassign、/complete、/cancel 均传 reason，改派另传 memberId。遵循幂等键与版本要求。无效责任区返回 422，版本过期返回 412，事项已结束返回 409。
- V58 起，临床及防疫变更快照按表增加责任人、版本、交接双方及操作人编号。处方仅记录状态、关联编号、人员和动作等追踪字段，不采集开具依据、限制内容或解除证据。病例正文、方案内容和防疫复查备注也不进入变更快照。旧快照不回填。
- 平台和场内审计按 actor、action、outcome、from、to、requestId 或 id 查询。时间区间左闭右开。changes 为 JSON 数组字符串或空值，按追踪编号和空间关联白名单字段。变更前后状态仅覆盖已接入的表，旧数据不追补。审计记录禁止常规更新、删除与清空。认证或授权错误等已处理的 API 失败独立提交，仅使用已验证的身份与场域，未确认场域的拒绝记录留在平台。

## 实现边界

- 账号与会话由 [system](../../backend/pighealth-system/src/main/java/com/linyi/pighealth/system) 基于 PostgreSQL 校验，密码使用 BCrypt，随机凭据仅存摘要。登录限流按实例和请求来源计数。生产部署还需配置 HTTPS、可信代理与统一限流，分离迁移和应用数据库账号。
- [farm](../../backend/pighealth-farm/src/main/java/com/linyi/pighealth/farm) 当前按场读取再裁剪目录，列表返回数组或目录对象。其他列表的完整游标分页、数据库行级策略及独立的跨人更正审批尚未接入。签发一次性凭据的接口不重放明文，丢失后应重新签发。
- [巡检与异常](field.md)使用 INSPECTION、INCIDENT 和 INFO 来源待办，点击详情回到业务页面，禁止通过普通日常任务接口直接办结。站内通知、外部提醒、管理者任职核验和[微信绑定](wechat.md)已接入。演示路由不连接真实业务数据。

## V93 账号恢复与工作交接

### 平台管理凭据遗失

1. 登记事件、人员、授权范围和时间。通过独立渠道核实本人及授权人身份。不得在工单、日志或聊天中记录验证码、口令和登录凭据。
2. 仍有其他有效管理员时，由另一名管理员核对账号和授权编号，按版本撤销遗失账号的管理员授权并确认旧会话失效。禁止本人撤权或直接为仍有特权的账号发普通重置码。
3. 确认特权已撤销且账号启用后，按普通账号重置，受控交付一次性凭据。核对旧设备已失效，新登录没有管理员身份。需要恢复权限时单独审批，重新授予并复核会话、审计和绑定状态。
4. 若没有其他可用管理员，停止普通重置流程。保全审计和备份，由系统所有者与独立运维人员共同核准恢复方案。先在隔离副本演练经批准的灾备恢复，核对恢复点、权限及数据差异。不得清空授权、重跑初始化、手改生产口令或直接覆盖在线库。当前没有在线紧急恢复接口。记录验收人与后续补设独立应急管理员的结果。

### 工作台接口

- 平台向 `POST /platform/accounts/{id}/sign-out-all` 提交原因、账号版本和幂等键。不能操作本人，不撤销微信绑定或任职关系。
- `GET /me/managed-farms` 与 `GET /me/farm-changes` 按当前场或个人空间本人范围读取。管理者在 `POST /me/farm-changes/{farm}/freeze` 或 `restore` 提交原因。平台在 `/platform/farm-changes` 查看，在 `/{id}/approve` 或 `/{id}/decline` 提交处理意见及申请时场版本。禁止自己审批。本人可在登录设备页查回执。批准及驳回通过个人消息提示，不包含申请原文。
- `GET F/members/{id}/impact` 返回管理者可见的未结事项、责任范围、候选和期限。页面结合拟调整授权展示影响。服务端仍按实时资格判断是否允许转交。工作轨迹 `GET F/work-items/{id}/steps` 复用当前待办可见性，仅投影授权字段。
- `POST F/work-items/{id}/offer` 提交工作版本、目标 memberId 和原因。通过 `GET F/work-transfers` 查询，再调用 `POST F/work-transfers/{id}/accept`、`decline` 或 `cancel`。仅目标人可接收或拒绝，管理者可取消。接收前重新核验期限、发起人、工作版本、原责任人和接收资格。
- `POST F/work-items/{id}/nudge` 和 `follow-up` 仅限管理者，须带工作版本与原因。分别限等待接诊的上报和开放中的病例。重复请求返回 409。未改变原期限，未代替责任兽医作决定。
