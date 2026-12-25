# 微信小程序开发

- 遵循[项目配图与图标约定](../AGENTS.md)，按手机竖屏和卡片比例生成合适的场景图，检查分包体积、弱网占位与 GIF 静态回退。保留可编辑 SVG 源文件，目标端不支持时从同一源文件导出兼容资源。

- 使用本目录的 uni-app、Vue 3、TypeScript 和独立 npm 锁文件。检查 [依赖](package.json) 中的 DCloud 包版本是否配套。不要从 Web 工程引入 Element Plus、浏览器 DOM API 或 Web 专用样式。
- 新页面在 [pages.json](src/pages.json) 注册。使用 uni-app 组件与生命周期。遵循根目录图标检查规则，先验证目标微信环境支持所选资源和着色方式。
- 涉及现场录入时验证弱网、重复点击、切换页面后的状态和失败重试。使用合成数据，不将微信密钥写入客户端。当前 [manifest.json](src/manifest.json) 使用项目微信 AppID，勿把微信 AppID 填入顶层 uni-app 应用标识。
- 从仓库根目录运行 `npm --prefix miniapp ci` 和 `npm --prefix miniapp run build`。开发时用 `npm --prefix miniapp run dev:mp-weixin`。生产编译产物为 `miniapp/dist/build/mp-weixin`，开发产物为 `miniapp/dist/dev/mp-weixin`。区分编译、微信开发者工具预览及真机验收。

- 对共享的受限 Markdown 长文本仅使用 core/richText.ts 与 uni-app 原生 rich-text 只读展示。禁止直接传入 API 原始 HTML；现场操作和签发仍是原来的文本协议。

- 处方执行仅使用本处方授权的 `stock-options`，必须人工选择实际批次及原库存单位的实际用量（正数、最多三位小数）。不得按处方要求推断剂量或由历史包装批号补造用量。真实库存扣减使用共享 `shared/medicine-stock.ts`（Web/小程序共用），受阻不带消耗；仅服务端允许的迁移前旧处方才可明确选择未追踪并填写原因。原草稿需回执优先、保留精确消耗/版本/幂等编号，不自动修改或重新执行；旧无用量草稿未收到回执时不能重发。

- 实际本地后端处方联动验收使用 `tests/stock-replay.mjs`（仅显式启用且 18087 隔离 QA 端口；stdin 提供合成处方、库存及账号，禁止主库使用）。该脚本替代微信 code 换取的登录步骤以获得 QA bearer，后续真实小程序 session、field、outbox 及 HTTP 全链路运行；不是微信真机测试。

- 健康科普仅经当前猪场的已发布文章查询及授权图片内容接口，禁止以任意 URL 渲染图片。独立 `article-content.ts` 仅允许服务端授权的 `article-image:<UUID>` Markdown 资源，原临床 Markdown 禁图/禁HTML规则不变；图片由原生 image 元件显示授权下载的临时文件。切场、切后台和撤权后清除文章正文及图片引用。

- 个人中心仅调用自身 `/me/profile`，资料与头像修改使用服务端最新 rowVersion，头像只接受本机选取的2MB以内 PNG/JPEG 并由后端重编码；禁止任意外部头像URL。邮箱验证码仅在服务启用且服务端确认送达后显示倒计时/已发送，验证码不持久化；切换邮箱、账号或超时清除旧输入。邮箱验证不改变登录或密码找回方式。

- 外部待办提醒按服务端 `channels` 展示组织网关、邮箱通道，旧网关接口仍兼容。订阅须明确选择及同意，邮箱仅以服务端已验证 eligible 为准；退订后不重放。SENT 仅表示通道接收而非本人已读，UNKNOWN 禁止重试，其他重试服从服务端 retryable，不展示收件人地址。
