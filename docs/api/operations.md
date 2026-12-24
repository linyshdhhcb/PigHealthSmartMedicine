# 平台失败任务

[接口契约](operations.openapi.yaml) · [工作台预览](../design/previews/platform-failures.png)

平台管理员在 Web 切换至平台工作台，打开「失败任务」，按类别或完整任务号查询。GET /api/v1/platform/failures 需要平台上下文，按页返回 items 和 hasMore，每页 20 项，记录查询审计。仅投影编号、失败时间、尝试次数、允许公开的错误分类及重试标志。未知错误显示 OTHER。旧版投递缺少失败时间时保留空值。

| kind | 展示范围 | 重试边界 |
|---|---|---|
| DOCUMENT | 公共库及私有库的最新失败尝试，附空间类型和行版本 | 公共文档沿用[知识任务接口](knowledge.md)和 If-Match，私有库由所属猪场管理者处理 |
| REMINDER | 失败的外部提醒，无收件账号和业务内容 | POST /api/v1/platform/failures/{id}/retry，带幂等键，只能重新排队既有任务 |

手工重试共用[本人重试](reminders.md)的次数上限，不能改写收件人、文案、网关或绕过订阅。提交时和发送前都重新检查收件人资格、待办及未读状态。重试资格变化时刷新列表。失败任务排查不提供正文、模型提示、文件地址或病例跳转。
