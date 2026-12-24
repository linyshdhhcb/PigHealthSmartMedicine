# 身份与猪场工作区

本页记录 Web 已接通的接口。[完整目标契约](api-design.md)包括后续模块。运行环境与首个管理员配置见 [README](../../README.md)。

## 从空库开场

1. 平台管理员进入「账号管理」创建普通账号，把一次性验证码通过受控渠道交给本人。验证码 30 分钟有效，重新签发会替换旧码。本人在登录页点击「激活账号 / 忘记密码」设置密码。重置后所有旧设备失效。
2. 平台管理员进入「猪场管理」登记唯一编码、名称、时区和首任管理者账号。将入场邀请码交给该账号本人。有效期 48 小时，可在筹备状态重发。验证码与邀请码都只在签发时显示。
3. 首任管理者登录，打开「处理邀请」接受任命。顶部选择已启用的猪场，依次建舍、建栏、建批次。批次初始存栏为零，在「分栏存栏」录入入栏数量与原因。
4. 管理者从「成员与分工」邀请已登记的普通账号。每条授权选择角色和舍或栏，未选区域时该条授权没有区域数据。舍级包含下属栏。可以添加多条，调整时完整替换，旧记录保留撤销时间。暂停后可重新授权，退场后需重新邀请。
5. 「管理交接」由管理者发起，接任人在自己的交接列表接受，平台复核后才生效。管理者账号被停用时场冻结，平台可指定已激活的接任人，经接受和确认后手动恢复。当前流程交接管理权限，不搬移未来巡检和诊疗任务。
6. 平台对已激活的账号授予或撤销平台管理权，禁止自行撤权。权限变更撤销目标账号原设备会话。平台身份不自带任何猪场权限。

## 接口速查

前缀 `/api/v1`，P 代表 `/platform`，F 代表 `/farms/{farmId}`。除登录与验证码设置密码外，以下请求均需 Bearer。登录返回 accessToken、sessionId、expiresAt。会话有效期 8 小时，Web 仅在内存保存令牌。平台与场内请求携带 `X-Context-Version`。每次切换后使用最新值，访问其他场时服务端返回 404。

| 入口 | 请求或结果 |
| --- | --- |
| POST /auth/sessions、/auth/password-resets | login、password、deviceKey 或 challenge、newPassword |
| GET /me、PUT /me/context | 返回 user、spaces、bindings。切换传 spaceId 和 contextVersion，传 null 回个人或平台空间 |
| GET /me/sessions、DELETE /me/sessions/{id} | 本人设备及退出。当前设备编号见 user.sessionId |
| GET/POST P/accounts、POST P/accounts/{id}/challenge、/enable、/disable | 创建传 login，其他操作传 reason。挑战码在 challenge 字段 |
| POST P/admin-grants、P/admin-grants/{grantId}/revoke | 授予传 targetAccountId，两者均传 reason 及目标账号版本 |
| GET/POST P/farms、POST P/farms/{id}/invitation、/freeze、/restore | 登记传 code、name、timezone、targetIdentity。重邀传 targetIdentity。冻结恢复传 reason |
| GET/POST F/invitations、POST F/invitations/{id}/revoke | 邀请传 targetIdentity、bindings 和可选 validTo。签发结果 challenge 为邀请码 |
| POST /invitations/accept、/invitations/decline | invitationToken，核对目标本人、时效和场状态 |
| GET F/members、PUT F/members/{id}/grants、POST F/members/{id}/suspend、/remove | bindings 数组每项含 role（WORKER 或 VET），houseId 和 penId 最多一个非空。暂停与移除需原因 |
| POST F/handovers、P/farms/{id}/handovers | 普通交接与紧急接任传 targetIdentity、reason |
| GET /me/handovers、P/handovers | 本人接受用 POST /me/handovers/{id}/accept，平台复核用 POST P/handovers/{id}/confirm，对应列表下均有 cancel |
| GET F/directory | 返回授权范围内的 houses、pens、batches、balances。空区域不返回场内记录 |
| POST F/houses、F/pens、F/batches | 传 code，舍栏还需 name，栏还需 houseId。舍栏支持 POST 子路径 /{id}/enable 和 /{id}/disable，批次支持 /{id}/archive |
| GET/POST F/stock-events | 最近 200 条分录。提交正整数 count、reason、source 和 target。位置为 batchId、penId、version，首次写入位置用 0。只给目标为入栏，只给来源为出栏，两者都有时可转栏或跨批次拆并 |
| GET P/audit-events、F/audit-events | 当前空间最近 100 条操作摘要，包含操作者、动作、对象、时间和请求编号 |

状态变更及存栏命令携带 UUID 格式的 `Idempotency-Key`。有 rowVersion 的既有对象变更带 `If-Match: "1"` 等版本头。余额版本冲突返回 412，应刷新后重新确认。场内写入通过场行锁串行化，转出、转入、明细、回执在一个事务内完成。禁止负存栏、停用有存栏的栏位、停用有可用栏位的舍和归档非空批次。

## 实现边界

- 账号与会话由 [system](../../backend/pighealth-system/src/main/java/com/linyi/pighealth/system) 基于 PostgreSQL 校验，密码使用 BCrypt，随机凭据仅存摘要。登录限流按实例和请求来源计数。生产部署还需配置 HTTPS、可信代理与统一限流，分离迁移和应用数据库账号。
- [farm](../../backend/pighealth-farm/src/main/java/com/linyi/pighealth/farm) 当前按场读取再裁剪目录，列表返回数组或目录对象。完整游标分页、数据库行级策略、历史位置区间、冲销和迟到更正流程尚未接入。签发一次性凭据的接口不重放明文，丢失后应重新签发。
- 兽医角色只开放本期基础目录。专业资质核验、诊疗签发、通用待办与消息、完整审计前后快照和微信绑定由后续模块接入。演示路由不连接真实业务数据。
