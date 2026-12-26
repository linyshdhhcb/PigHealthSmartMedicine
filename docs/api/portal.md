# 牧知官网与普通账号

## 访问边界

| Web 路径 | 访客 | 登录后 |
| --- | --- | --- |
| `/`、`/search` | 官网、跨目录搜索 | 相同 |
| `/diseases`、`/medicines` 及子路径 | 分类、名称和别名检索、详情、原始出处 | 相同 |
| `/ask` | 登录和注册入口 | 在官网资料范围内独立提问、查看引用、清空本页问答 |
| `/register`、`/login` | 普通账号注册、已有账号登录、激活或重置 | 返回官网或已授权的工作台 |
| `/workspace` | 原有登录界面 | 本人资料和邀请，业务菜单需单独授权 |

从问答页注册或登录会返回问答。登录后的跳转目标只识别站内 `next=ask`。已有的 `/#work/...` 深链接仍进入工作台并照常校验权限。未加入猪场的账号可直接问答。原有员工在官网使用的也是同一公开资料。

## 接口

下列路径均基于 `/api/v1`。

- `GET /public/catalog?kind=DISEASE` 或 `kind=MEDICINE`。无需 Cookie，返回完整公开数组。字段为 `kind, slug, title, category, aliases, summary, cautions, source, sourceUrl`。名称、别名、分类和正文检索在浏览器进行。找不到条目时可返回列表。
- `POST /auth/registrations`。仅接收 JSON 字段 `login`、`password`，按 Web 同源请求校验，需 `X-PigHealth-Web: 1`。沿用已有账号规范、BCrypt 和登录限流。账号名忽略大小写，密码至少 12 字符、最多 72 个 UTF-8 字节。要求系统已有启用的管理员。创建普通账号和记录 SELF_REGISTER 审计在一个事务内完成。成功返回空 201，Web 再调用原登录接口建立会话。重名或未完成引导返回 409 REGISTRATION_UNAVAILABLE，原账号不变。不得指定管理权、角色、猪场或微信绑定。
- `POST /me/knowledge-answers`。沿用现有登录会话、身份和空间版本校验，提交 `question`，最多 500 字。返回 `answer`、`mode` 及 `references`。每条引用只含官网的 `kind, slug, title`。匿名返回 401，输入无效返回 422，单实例每账号自然分钟超过 30 次返回 429。
- RETRIEVAL 表示本地名称、别名或主题匹配，最多引用三项资料，回答取自相应的概要和提示。NO_MATCH 表示无可用依据或超出公开范围。SAFETY 表示不提供诊断或具体用药建议。不会按问句检索猪场、内部知识库和工作台对话，不调用外部模型。页面内存保留最近十轮，退出或换号即清除，不落入浏览器持久存储。

## 内容维护与验收

[公开条目](../../backend/pighealth-knowledge/src/main/resources/portal/catalog.json)独立于场内目录与科普文章。增补时核实公开来源和再使用条件，以原创摘要表达，保留发布机构及 HTTPS 原文地址。标识全局唯一，使用小写字母、数字与中横线。资源随后端构建，修改后需重新构建启动。对外发布前由专业人员复核内容。生产部署还应核对 HTTPS、同源配置和多实例统一限流。

[浏览器回归](../../frontend/tests/portal-browser.py)会在指定的测试环境创建一个随机普通账号。只对已引导的隔离 V96 演示库启动专用后端。保持业务库和微信环境独立。若测试后端位于 19111，另开终端运行以下命令。

```powershell
$env:PIGHEALTH_DEV_API_PORT = '19111'
npm --prefix frontend run dev -- --host 127.0.0.1 --port 5721 --strictPort
```

确认代理连到隔离环境后，使用装有 Playwright 和 Chrome 的测试机执行 `python -B -X utf8 frontend/tests/portal-browser.py --isolated-5721`。测试覆盖游客访问信息、注册和再次登录、账号与场内访问隔离、问答来源、撤销会话及 390px 和 320px 布局。
