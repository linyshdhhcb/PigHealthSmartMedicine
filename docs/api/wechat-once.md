# 微信一次性待办提醒

默认关闭。仅在受控环境使用已审核的单个 thing 类型字段模板。小程序配置 VITE_WX_TODO_TEMPLATE_ID，服务端 PIGHEALTH_WECHAT_TODO_TEMPLATE 必须一致，PIGHEALTH_WECHAT_TODO_FIELD 为审核后的字段名（如 thing1）。服务端另需现有 PIGHEALTH_WECHAT_APP_ID、PIGHEALTH_WECHAT_SECRET 与 PIGHEALTH_WECHAT_ONCE_KEY（独立随机 32 字节的 Base64，所有节点保持一致）。密钥由部署环境注入，禁止进入客户端、日志或仓库。

用户主动点击并在微信同意后，小程序获取新登录码，向 /api/v1/farms/{farm}/wechat-reminders POST code 和 templateId。后端换取标识，与当前会话绑定、账号、授权版本、猪场重新比对。成功返回 204。拒绝授权、切场或页面隐藏时不得发起后续登记。客户端不能直接指定接收者。登记不代表微信实际准许投递。

每个绑定只保留最新一次，最长 24 小时。服务端每 30 秒检查新产生的未读、未完成、本场本人负责且仍有栏位权限的待办。退出、切场、撤权或解绑后不再领取。领取先清除加密的接收者并置 UNKNOWN，再调用微信固定地址。只发固定提示及 pages/index/index?entry=todo，不携带业务正文。ACCEPTED 仅表示接口受理，REJECTED 表示拒绝，网络结果未知不自动重发。授权后密钥变更会使尚未发送的旧授权不可用。

本地测试用合成微信响应和隔离 PostgreSQL 核对绑定、重复消费、拒绝、超时和密文清理。真实验收需配置合法 HTTPS 域名与模板，真机分别拒绝、同意、切场、断网及恢复登录，核对仅新待办触发一次且点击后重新鉴权。不得用生产账号或真实病例做联测。
