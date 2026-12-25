# F26 外部待办提醒

[接口](reminders.openapi.yaml) · [Web 设置预览](../design/previews/reminder-settings.png)

Web「登录设备」共用本人订阅，兼容小程序原有网关订阅。默认关闭。组织网关和已核验邮箱各自独立订阅，覆盖该账号所有空间，仅处理订阅后新增的站内通知。退订、已读或失权不改变业务待办状态。退订取消尚未发送的投递，不能撤回已经交给网关的消息。

## 组织网关

部署时设置 PIGHEALTH_REMINDER_URL 和 PIGHEALTH_REMINDER_KEY。固定 HTTPS 地址，不接受用户输入的网址、重定向、查询串和内联凭证。本地测试只允许 127.0.0.1 使用 HTTP。缺少配置时拒绝新订阅，仍可退订，业务和站内通知照常运行。

向组织网关 POST JSON，Authorization 使用 Bearer 密钥，Idempotency-Key 使用稳定的投递 UUID。X-PigHealth-Signature 是 `sha256=<hex HMAC-SHA256>`，密钥为 PIGHEALTH_REMINDER_KEY，签名原文为 UTF-8 的 `投递UUID + '\n' + 精确请求体`。请求体只有以下两项。

```json
{"recipient":"00000000-0000-4000-8000-000000000001","template":"INBOX_PENDING"}
```

组织网关负责事先核实账号 UUID 与收件渠道的绑定，按幂等键去重，发送固定文案“你有新的待办提醒，请登录牧知查看”。无有效绑定应拒绝。禁止携带业务标题、诊疗信息、猪场、联系方式或直接访问资源的链接。网关返回 2xx 只代表接收成功。微信登录所用 AppID 不提供推送权限，本模块没有直接调用微信订阅消息接口。

## 邮件通道

单独开启 `PIGHEALTH_REMINDER_EMAIL_ENABLED=true`（默认 false），复用个人中心已有 `PIGHEALTH_SMTP_HOST/PORT/USERNAME/PASSWORD/FROM/STARTTLS/SSL` 的部署配置。非回环 SMTP 要求 STARTTLS 或 SSL 并校验主机身份；用户名和密码成对配置，发件地址校验。未完整配置时不开放订阅。独立于邮箱验证码开关。不可从客户端提交网关 URL、SMTP 主机、密码或任意收件地址。

本人仅能向个人中心已经通过所有权验证的邮箱订阅固定模板，标题“牧知待办提醒”，正文“你有新的待办提醒，请登录牧知查看。”；没有病例、猪场、诊疗、手机号或资源链接。邮箱地址或核验时间变化时数据库事务内自动退订并取消未发送任务，需重新同意。邮件发送至 SMTP 返回成功表示服务器已接收，不保证收件箱、已读或最终送达。

SMTP 的 Message-ID 基于投递 UUID；但标准 SMTP 不能保证远端幂等。连接前失败、明确 4xx 拒绝可自动重试；明确 5xx 或认证失败直接进入失败；发送开始后的无法确定结果的中断、超时与过期租约标记 `FAILED/UNKNOWN`，无论本人或平台均不可重试，避免重复邮件。已经发出的请求不能撤回。

## API 兼容

GET /me/reminders 的旧字段 configured、subscriptionId 和 items 保留组织网关语义。新增 channels 数组按 GATEWAY、EMAIL 分别返回 channel、configured（配置就绪而非终端可达）、eligible（邮件所有权核验）、subscriptionId 和 items。投递记录包含 id、state、attempt、retries、lastError、createdAt、nextAt、sentAt、failedAt、retryable；不返回收件地址、账号ID、业务内容。POST /me/reminders 请求体 `{"channel":"EMAIL"}` 或 `{"channel":"GATEWAY"}`，省略 channel 仍订阅 GATEWAY。验证邮箱失败 409，通道不可用 409。对应订阅 stop 和 deliveries retry 路径保持不变，仍须当前授权及稳定幂等键。平台失败页只显示通道、编号、错误分类和重试资格，不扩大临床查看权限。

## 投递与恢复

- 站内通知和外部队列在同一事务入库，沿用业务对象、事件、接收人和轮次去重。每条通知对每个订阅单独去重；重新订阅不会重放历史。
- 每次发送前核验订阅、账号、场状态、有效角色、责任范围、轮次、未读及待办状态。通知超过 24 小时不再发送。调用在数据库事务外执行。已发出的网络请求无法中途保证撤回。
- 30 秒租约，过期可回收，旧尝试号不能覆盖新结果。组织网关的网络异常、408、429 与 5xx 以及邮件明确未投递的暂时失败分别在首次失败后 30 秒和再次失败后 120 秒重试，其他非成功响应直接标为失败。每轮最多三次发送，本人和[平台运维](operations.md)合计最多追加三轮手工重试。页面显示最近 24 小时仍可办理的记录，优先失败，最多 30 条。
- 排查使用投递编号及错误分类，不记录网关响应正文或密钥。订阅、退订和人工重试要求幂等键并审计。上线前以组织测试账号核对收件人映射、去重和退订；不得用真实病例作投递样本。
