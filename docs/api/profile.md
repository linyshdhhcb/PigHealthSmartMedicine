# 个人中心与邮箱验证（F30）

所有已登录角色仅能读取、编辑本人资料，身份与授权仍以账号和会话为准。Web与合法微信小程序会话共用接口，详情见 [08 小程序兼容](profile-miniapp.md)。头像上传仅接受可解码的图片，服务端重新编码为 PNG；不接受任意 URL 或 SVG。变更资料与头像需携带当前版本 `If-Match`。邮箱不是登录名，也不用于找回密码。

| 方法 | 路径（`/api/v1`） | 行为 |
| --- | --- | --- |
| GET | `/me/profile` | 本人当前资料、版本及验证码开关 |
| PUT | `/me/profile` | 昵称、真实姓名、电话、简介；关闭验证时可保存未验证邮箱 |
| POST | `/me/profile/avatar` | multipart `file`，上传并规范化头像 |
| DELETE | `/me/profile/avatar` | 恢复默认头像 |
| POST | `/me/profile/email/code` | `{email}`，启用时请求验证码 |
| POST | `/me/profile/email/verify` | `{email,code}`，启用时验证并绑定邮箱 |

邮箱功能默认关闭；启用后更换邮箱必须完成验证。验证码有效期 300 秒，只能在当前账号及请求会话使用；错误五次或成功即作废。账号和目标地址均限制 60 秒间隔及每小时五次发送。发送失败作废，不返回验证码，数据库仅保留 HMAC 摘要。已验证邮箱唯一。关闭时不发送邮件，原密码登录不变。

## 配置

后端 `application.yml` 的 `pighealth.email.verification-enabled` 默认为 false；部署时设置 `PIGHEALTH_EMAIL_VERIFICATION_ENABLED=true` 并提供以下环境变量，重启后端生效：

- `PIGHEALTH_EMAIL_VERIFICATION_SECRET`：至少 32 字节随机密钥，禁止提交仓库。
- `PIGHEALTH_SMTP_HOST`、`PIGHEALTH_SMTP_PORT`（默认 587）、`PIGHEALTH_SMTP_FROM`。
- `PIGHEALTH_SMTP_USERNAME`、`PIGHEALTH_SMTP_PASSWORD`（服务商要求时成对配置）。
- `PIGHEALTH_SMTP_STARTTLS`（默认 true）、`PIGHEALTH_SMTP_SSL`（默认 false）。外部 SMTP 必须启用 TLS，两种模式不可同时开启。

实际外部邮箱投递需使用部署方 SMTP 账号另行验收；禁止将真实密钥写入 SQL、日志或仓库。
