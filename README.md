# 牧知 · PigHealthSmartMedicine V2

## 牧知官网与工作台

Web 默认首页为[牧知官网](http://127.0.0.1:5173/)，访客可浏览[疾病百科](http://127.0.0.1:5173/diseases)、[药品查询](http://127.0.0.1:5173/medicines)。[注册普通账号](http://127.0.0.1:5173/register)或登录后可使用[智能问答](http://127.0.0.1:5173/ask)。首次部署须先初始化受控平台管理员。注册不分配猪场权限。

官网问答使用公开目录和经审核发布的全员公共资料。要启用生成回答，请在平台[模型配置](docs/api/models.md)中探测并启用公共范围的对话模型。未启用时可查阅匹配的公开资料。模型服务可能按调用计费。

已有员工可直接访问[工作台](http://127.0.0.1:5173/workspace)。部署时配置 Web 历史路由回退到 `index.html`，保留 `/api` 独立转发。权限、公开内容维护和验收见[官网接口](docs/api/portal.md)。

## 数据库 V97

V97 增加官网个人会话和问答记录，支持流式回答、连续追问、跨设备恢复、改名和删除。模型需支持兼容的 SSE 对话流，代理应关闭缓冲。问答保存在本人账号下，请勿输入敏感信息。

[同场 64 人持续读写](docs/engineering/v96-perf64.md)和[并发与页面性能报告](docs/engineering/v96-performance.md)记录了优化对照及隔离环境复跑方法。后端为新建的应用池连接设置 `jit=off` 和 `join_collapse_limit=4`，不修改 PostgreSQL 全局配置。若需比较大型统计查询，可在隔离实例把 `spring.datasource.hikari.connection-init-sql` 设为 `SET jit = DEFAULT; SET join_collapse_limit = DEFAULT`，重启该实例后复测。已自定义连接初始化语句的部署应先检查实际生效值。

V93–V96 新增猪场启停申请与普通交接、现场时间和出栏分类、跨日预警、资料续审与排序对照、档案纠错。现有部署升级前先备份，原数据库结构与增量说明见[数据库设计](docs/database/database-design.md)。

V92 扩展异常状态约束，保留已撤销上报。启动新版后端会自动迁移目标库，请先确认连接并备份。以下结构资料对应 V91 基线。

[九域 ER 图与升级回退步骤](docs/database/v91-domains.md) · [触发器与函数](docs/database/v91-triggers.md) · [结构取舍](docs/engineering/decisions/0002-database-boundaries.md)

从 V88 升级前请先备份并在隔离副本验证，停用旧实例后再迁移。V90 移除方案头四个重复字段，旧包不能与新库混用。升级后在副本运行 [只读核查](scripts/check-schema-v91.sql)。

## 隔离库备份与告警检查

仅在本机隔离环境使用 Python 3.11+ 和项目 PostgreSQL 容器。建议空闲时每日创建一次，每小时检查一次，连续运行环境可由已有调度器调用以下命令，示例库名须换成实际 QA 库。脚本不会注册系统任务、连接生产库或自动删除快照。

```powershell
python scripts/qa_backup.py create --database muzhi_qa_series_2612
python scripts/qa_backup.py check --database muzhi_qa_series_2612 --hours 26
python scripts/qa_backup.py monitor --database muzhi_qa_series_2612 --hours 26
python -B scripts/test_qa_backup.py
```

命令仅输出 UTC 时间、组件名与状态。非零退出时检查缺失、过期、摘要不符或备份工具错误。快照位于当前账号 LOCALAPPDATA 下的 Muzhi/qa-backups 或用户主目录同名子路径，含隔离库数据，请限制本机访问并按需清理。创建时使用 pg_restore --list 核对目录，检查时核对最新快照摘要和时效。摘要不提供防篡改保证。

monitor 同时检查 127.0.0.1 的 18080 端口和备份，任一异常返回非零退出码，可由本机调度器每五分钟检查。只输出组件、状态和 UTC 时间，不跟随重定向。未自动安装调度任务。实际恢复和 MinIO 对象回读使用 [隔离恢复演练](scripts/restore-drill.py)，它重新获取联测库快照。上面的数据库快照不含对象内容。服务存活可通过本机 GET /api/health 核对，数据库、文件服务和模型可用性需独立验证。

生猪健康管理智慧医药系统。当前分支为独立工程基线，旧版保留在 `master`。

V2 产品规划见 [需求说明](docs/product/PRD.md)、[角色权限](docs/product/user-roles.md)、[业务流程](docs/product/business-flows.md)、[功能清单](docs/product/feature-list.md) 和 [菜单结构](docs/product/menu-structure.md)。

V2 技术设计见 [系统架构](docs/architecture/system-design.md)、[数据库与 ER 图](docs/database/database-design.md)、[HTTP API 与事件流](docs/api/api-design.md) 和 [RAG 架构与评估](docs/architecture/rag-design.md)。这些文档描述目标方案，当前已实现能力见下方工程边界。

接续开发请先读 [Codex 开发指南](AGENTS.md)，再查看 [当前进度与交接](docs/engineering/STATUS.md) 和 [架构决策](docs/engineering/decisions/README.md)。

## 本地启动

使用 JDK 25、Maven 3.9、Node.js 24、npm 和 Docker Compose V2。在仓库根目录打开 PowerShell，确认 `JAVA_HOME` 指向 JDK 25。

首次在空账号库启动前，在当前终端设置平台管理员账号和密码。账号使用 3–64 位字母、数字或 `_.@+-`，密码至少 12 个字符、最多 72 个 UTF-8 字节。没有内置密码。已存在账号时不会覆盖凭据，后续启动直接运行开发脚本即可。

```powershell
$env:PIGHEALTH_ADMIN_LOGIN = Read-Host '管理员账号'
$env:PIGHEALTH_ADMIN_PASSWORD = [System.Net.NetworkCredential]::new('', (Read-Host '管理员密码' -AsSecureString)).Password
```

```powershell
try { ./scripts/dev.ps1 } finally {
    Remove-Item Env:PIGHEALTH_ADMIN_LOGIN,Env:PIGHEALTH_ADMIN_PASSWORD -ErrorAction SilentlyContinue
}
```

脚本首次运行会在 `deploy/.env` 生成随机的本地数据库与对象存储密码，启动依赖、构建后端并在前台运行。该文件不纳入 Git，保留数据卷时请保留密码。启动脚本也从该文件读取可选的 PIGHEALTH_WECHAT_APP_ID 和 PIGHEALTH_WECHAT_SECRET，现有环境变量优先。微信登录两项必须同时配置或同时留空。脚本使用 `qa-verify` 构建目录隔离 IDE 增量编译产物，复制到 `target/dev-runtime.jar` 运行。已通过 `mvn -f backend/pom.xml -Pqa-verify clean verify` 构建时可用 `./scripts/dev.ps1 -SkipBuild` 复用该包。访问 [健康检查](http://127.0.0.1:18080/api/health) 可查看 HTTP 服务状态。

另开一个终端运行 Web 开发服务器。开发代理会把 `/api` 转发至本机 18080 端口。

```powershell
npm --prefix frontend ci
npm --prefix frontend run dev
```

打开终端显示的地址进入[登录页](docs/design/previews/login.png)。先创建普通账号，再登记猪场并指定该账号。对方用一次性验证码设置密码，登录后在「处理邀请」输入入场邀请码，接受后从顶部选择猪场。详见[开场步骤及接口](docs/api/workspace.md)。Web 登录在同一浏览器固定 8 小时有效，新标签、刷新及关闭重开会重新验证服务端会话；升级旧登录方式后首次需重新登录。生产使用同源 HTTPS，TLS 代理填写 PIGHEALTH_WEB_ORIGIN，详见[安全会话](docs/api/workspace.md#接口速查)。

登录后在顶栏进入[消息中心](docs/design/previews/work-items.png)。个人收件箱处理邀请和接任，平台队列复核交接，猪场管理者可以按栏位和角色分派任务。场内管理者和平台管理员可分别查看本空间的操作审计。见[消息中心与审计说明](docs/api/workspace.md#消息中心与审计)和 [OpenAPI](docs/api/inbox.openapi.yaml)。

进入猪场后可使用[健康巡检与异常上报](docs/api/field.md)。管理者先配置责任区、批次存栏与兽医值班，再创建巡检计划。现场人员也可直接临时上报。附件使用本地 MinIO，开发脚本会传递存储凭据。兽医可进入[接诊队列](docs/api/triage.md)处理异常、退回补充或建案。详见 [OpenAPI](docs/api/field.openapi.yaml)。

平台管理员和猪场管理者可进入[知识库](docs/api/knowledge.md)登记资料并核对质量报告。文档解析使用内嵌 JDocIndex，原件和产物使用 MinIO，处理成功后等待专业复核。已下载语料可按[批量登记](docs/api/knowledge.md#已许可语料批量登记)导入。可使用[本机硅基流动配置](docs/api/models.md#本机硅基流动配置windows-开发环境)加载加密密钥。

微信小程序使用独立的 uni-app 工程。构建后将 `miniapp/dist/build/mp-weixin` 导入微信开发者工具。项目微信 AppID 为 `wx54acde2424a69af2`。服务端设置同值的 `PIGHEALTH_WECHAT_APP_ID`，通过私有环境注入 `PIGHEALTH_WECHAT_SECRET`。在 `miniapp/.env.local` 配置 `VITE_API_ORIGIN` 为已登记的 HTTPS 服务源地址，不含 `/api/v1`。

```powershell
npm --prefix miniapp ci
npm --prefix miniapp run build
```

按 Ctrl+C 停止应用。执行 `docker-compose -f deploy/compose.yaml down` 停止依赖并保留数据卷。仅安装 Compose 插件时将命令中的 `docker-compose` 换成 `docker compose`。

### 本地四角色演示账号（可选）

**首次体验优先使用 [V96 双场四角色演示数据](deploy/demo-browser-v96.md)。** 独立空库导入已包含下表账号、双场 502 头存栏、25 份巡检、26 条异常、12 个病例、13 篇文章和 45 条未办工作。使用该流程请跳过本节的账号初始化。

数据库迁移成功后，在仓库根目录单独执行：

```powershell
pwsh -NoProfile -File scripts/seed-demo.ps1 -ConfirmLocalDemo
```

| 账号 | 角色 | 初始密码 |
| --- | --- | --- |
| demo_admin | 系统管理员（平台） | 123.123 |
| demo_manager | 演示猪场管理者 | 123.123 |
| demo_vet | 演示猪场兽医 | 123.123 |
| demo_worker | 演示猪场养殖人员 | 123.123 |

后三个账号登录后选择「演示猪场（仅本地测试）」，兽医与养殖人员仅授权演示一舍。种子包含空场舍和栏位，不创建真实业务记录。演示凭据只用于回环地址的本地测试，不得用于生产、对外发布或公网访问。正常用户密码规则仍至少 12 个字符。演示 SQL 位于 `deploy/demo-seed.sql`，不在 Flyway 迁移中自动执行；重复执行不会重置密码、恢复已撤销授权或覆盖原账号。正式部署必须使用 README 前面的安全初始化流程。

### 四角色联动演示

[双场四角色演示指南](deploy/demo-browser-v96.md)包含快速导入、数据验收、按当前时间重放以及各角色可继续操作的入口。新建 V96 或 V97 库默认导入完整快照。重现[旧基础样例](deploy/demo-browser-v92.md)可加 `-BaselineOnly`。下方为另一套独立的小型样例，使用不同的空库，勿叠加。


在 Windows 本机启动开发后端、初始化上表账号后，使用装有 `requests` 的 Python 3.10+ 运行以下命令。仅供专用本地演示环境使用。平台文章会对本机所有猪场可见，脚本会产生站内消息和审计记录。

```powershell
python scripts/seed_demo_story.py --confirm-local-demo
python scripts/seed_demo_story.py --confirm-local-demo --check-only
```

脚本核验本机 Docker、回环监听、演示账号和会话归属。存在有效订阅或待发送微信授权时拒绝执行。写入通过业务接口完成，每步按固定回执续跑。第二条命令只核验业务数据和权限，登录、退出仍会产生会话记录。中断时可重新运行第一条命令。不要清除回执或手工修改未完成的演示链。已完成的任务不会被重置，任务截止时间也不会刷新。

| 角色 | 建议体验顺序 |
| --- | --- |
| 管理者 · Web | 在待办分派 01 批次活动偏少的上报，再派发「入栏登记核验」。 |
| 兽医 · Web | 接诊 02 批次饮水点异常，在病例中复查 01 批次的反馈，查看 02 批次耳标核对的结案记录。 |
| 养殖人员 · 小程序 | 刷新工作列表，开始 01 批次交班巡栏，反馈 03 批次采食观察的核对任务，处理 02 批次防疫档案。 |
| 系统管理员 · Web | 在文章管理检查「补传前怎样确认回执」草稿，发布后让养殖人员刷新文章列表，核对可见性变化。 |

初始有 3 栏、84 头、6 份耳标及称重记录。03 批次异常从巡检转入病例，防疫标识抽查另有 10/12 头已完成，剩余两头待核实。所有场景均为虚构记录，不含用药指令。

## Codex 项目工具

在受信任的仓库根目录启动 Codex。[项目技能与来源](.agents/SOURCES.md) 随 Git 分发。[项目级 MCP 配置](.codex/config.toml) 只对本项目生效。已有会话未列出新工具时重新打开项目。用 `codex mcp get context7` 和 `codex mcp get pighealth_postgres` 核对配置。

- Context7 连接远程文档服务，仅发送公开的库名和技术问题，避免发送项目源码、业务数据或密钥。
- Postgres MCP Pro 使用 Docker、固定镜像摘要和 restricted 模式。先启动本项目的 PostgreSQL。首次使用新开发库时，在仓库根目录执行 `./scripts/setup-postgres-mcp.ps1` 一次。已有本地凭据时无需重复运行。首次启动 MCP 时 Docker 需要能获取镜像。
- 本地凭据位于 Git 忽略的 `.codex/postgres.local`，与开发库数据卷配套。只读角色可查询 public 中已有表及后续由 pighealth 创建的表。仅限本地开发数据。脚本不会覆盖已有文件或角色。禁止将连接串复制到提交或日志中。

## 工程边界

| 目录 | 用途 |
| --- | --- |
| backend | [Spring Boot 4.1 模块化单体](docs/engineering/decisions/0003-spring-boot-4.md)。boot 负责启动，common、system、farm、health、clinical、medicine、knowledge、ai 分别承载公共能力、权限、猪场、巡检、诊疗、医药、知识库和 AI |
| shared | Web 与小程序共同引用的 TypeScript 源码，包括会诊授权检查。构建任一客户端时保留此目录 |
| frontend | Vue 3、TypeScript、Pinia、Vue Router、Element Plus、Tailwind CSS、Hugeicons、ECharts。首页为真实业务入口，[演示原型](docs/design/ui-ux.md) 位于 `/prototype`，另有[图鉴](docs/design/icons.md) `/icons` 和连接检测 `/health` |
| miniapp | uni-app 微信小程序启动页 |
| deploy | 本机 PostgreSQL 17 + pgvector (15432)、Redis (16379)、MinIO (19000 / 19001) |

[JDocIndex](https://github.com/linyshdhhcb/JDocIndex) 0.1.1 以 Spring Boot Starter 内嵌运行。DocumentProcessingService 将文档处理交给单线程有界队列，生成复核材料。每个本地索引目录只允许一个写入实例。Starter 的 LocalIndex 使用内存中的活动索引。Flyway 已覆盖 vector、身份权限、猪场与存栏表。已有独立专业复核、发布、pgvector 向量写入、授权混合检索、重排、引用问答和检索实验；未经复核和发布的资料不参与线上检索。

## 验证

```powershell
mvn -f backend/pom.xml clean verify
npm --prefix frontend run build
npm --prefix miniapp run build
```

默认后端测试执行真实文本文档处理，无需数据库。要同时验证数据库迁移与 HTTP 接口，在本地依赖启动后使用单独的 PowerShell 会话运行以下命令。仅连接开发数据库。

```powershell
$env:DB_PASSWORD = ((Get-Content deploy/.env | Select-String '^DB_PASSWORD=').Line -split '=', 2)[1]
$env:PIGHEALTH_DB_TEST = 'true'
mvn -f backend/pom.xml clean verify
```

### 本地完整验收

按[验收环境说明](docs/engineering/ACCEPTANCE.md)准备两个独立测试库和隔离 MinIO，在 Git 工作区执行下列命令。常规回归读取 DB_URL，联测使用同一 PostgreSQL 实例上的另一个库。请将示例库名替换为本次专用库名。

```powershell
pwsh -NoProfile -File scripts/verify-local.ps1 -RaceDatabase muzhi_qa_race_example
```

### 增强功能与首版验收

工作台支持[每日趋势与授权导出](docs/api/exports.md)，知识库内可进行[检索实验](docs/api/experiments.md)。[外部提醒](docs/api/reminders.md)默认关闭，配置组织网关后由本人主动订阅。小程序支持[个体档案](docs/api/animals.md)、[防疫任务](docs/api/prevention.md)和[处方执行](docs/api/prescriptions.md)。

查看[首版业务验收记录](docs/engineering/ACCEPTANCE.md)了解并发接诊、跨场权限与 MinIO 附件测试的隔离环境要求和复现命令。

### 个人中心（F30）

Web 右上角头像进入[个人中心](docs/api/profile.md)，支持昵称、真实姓名、电话、简介、邮箱和头像。邮箱验证码由后端配置控制，默认关闭；不改变原登录流程。开启时按接口文档配置 SMTP 与独立随机密钥。

## 生猪健康知识资料与第三方许可证

[知识资料授权提交包](docs/pig-health-knowledge/github-ready/README.md)独立于软件代码的 MIT 许可。论文、电子手册及官方法规正文按各自原许可/法律属性保留，详情见[第三方资料许可与署名](docs/pig-health-knowledge/github-ready/THIRD-PARTY-NOTICES.md)。其余完整本地语料只保留官方来源链接，不公开复制。知识资料不是医疗处方或自动诊疗依据。

微信一次性待办授权默认关闭，配置与验收见[微信待办提醒](docs/api/wechat-once.md)。模型费用与追问开关见[模型配置](docs/api/models.md)。
