<p align="center">
  <img src="frontend/public/brand/pig.webp" width="100" alt="牧知，戴小帽的绿色小猪">
</p>

<h1 align="center">牧知 · PigHealthSmartMedicine</h1>

<p align="center"><strong>生猪健康管理与兽医协作平台</strong></p>
<p align="center">巡栏发现异常，兽医接诊，现场反馈，复查结案。每一步都能回看。</p>
<p align="center">
  <a href="#运行截图">运行截图</a> ·
  <a href="#角色与权限">角色与权限</a> ·
  <a href="#功能清单">功能清单</a> ·
  <a href="#技术架构">技术架构</a> ·
  <a href="#本地启动">本地启动</a> ·
  <a href="#文档导航">文档导航</a>
</p>

[![牧知官网首页，支持搜索疾病、症状和药品，提供疾病百科、药品查询与智能问答入口](docs/readme/portal-home.jpg)](docs/readme/portal-home.jpg)

**牧知 V2** 提供面向公众的生猪健康知识官网、面向猪场团队的 Web 工作台和微信小程序。访客可以查资料，普通用户可以带着上下文追问。加入猪场后，成员按分工处理巡检、异常、病例、防疫和用药任务。

## 一次异常，如何跟到结案

假设早班巡检时，养殖人员发现同一栏里有几头猪采食减少。换班后，接手的人需要知道哪一栏出了问题、兽医确认了什么、谁来执行，以及何时复查。

| <img src="frontend/public/icons/inspection.svg" width="48" alt=""><br>01　现场发现 | <img src="frontend/public/icons/triage.svg" width="48" alt=""><br>02　兽医接诊 | <img src="frontend/public/icons/assignment.svg" width="48" alt=""><br>03　执行反馈 | <img src="frontend/public/icons/followup.svg" width="48" alt=""><br>04　复查结案 |
| :--- | :--- | :--- | :--- |
| 从巡检记录发起异常，关联场舍、栏位、批次和现场照片。 | 核对现场记录，要求补充或建立病例。必要时邀请另一名兽医会诊。 | 责任兽医确认并签发方案。执行人从待办打开任务，反馈实际情况。 | 责任兽医对照方案版本和执行记录，决定继续观察、调整方案或结案。 |

关键节点会产生相应的待办、通知和审计记录。管理者可以跟进未分派的工作，报告人可以回看异常进展。试用时，可用 [双场演示数据](deploy/demo-browser-v96.md) 里的「灰耳标 27」病例核对执行反馈和复查通知。

## 运行截图

以下截图来自本地 V97 独立演示环境，使用虚构的猪场、账号和业务记录。点击图片可查看原图。

### 管理者看全场

[![智慧养殖运行管理中心，按场舍展示存栏、异常、巡检进度、病例阶段和药品库存](docs/readme/farm-dashboard.jpg)](docs/readme/farm-dashboard.jpg)

演示主场有 **5 栋场舍、21 个栏位、384 头账面存栏**。其中 19 栏有存栏记录，另外 2 栏尚未登记。大屏保留这一区别，方便管理者安排核实。场区布局根据业务记录绘制，展示登记时的情况，不代表现场测绘或实时设备读数。

### 四个角色的日常工作

| 养殖人员 · 健康巡检 | 兽医 · 病例与会诊 |
| :--- | :--- |
| [![养殖人员查看巡检任务、所在栏位、截止时间与进度](docs/readme/worker-inspections.jpg)](docs/readme/worker-inspections.jpg) | [![兽医并排查看病例列表、上报来源、现场摘要和专业记录](docs/readme/vet-cases.jpg)](docs/readme/vet-cases.jpg) |
| 接着填写早班水线回访，核对下一项巡检的栏位与时限。 | 从病例回看原始上报，核对专业确认、方案和执行反馈。 |
| **猪场管理者 · 3D 智慧猪场** | **系统管理员 · 文章管理** |
| [![管理者在三维场区和场舍树之间定位异常栏位](docs/readme/farm-3d.jpg)](docs/readme/farm-3d.jpg) | [![平台管理员按标题、分类和状态管理健康科普文章](docs/readme/platform-articles.jpg)](docs/readme/platform-articles.jpg) |
| 选中场舍查看各栏存栏和异常分布，定位要跟进的区域。 | 核对草稿、发布和撤回状态，维护面向成员的科普内容。 |

### 公众查资料，登录后接着问

官网内置 **36 条疾病与健康观察资料、37 条药品与安全用药资料**。下图为手机宽度下的 Web 页面。从「仔猪腹泻」详情进入问答，可以先了解要记录哪些信息，再追问哪些表现需要特别注意。点击回答旁的链接图标即可核对依据。

| 疾病百科 · 追溯原文 | 药品查询 · 分类检索 | 智能问答 · 多轮追问 |
| :---: | :---: | :---: |
| [![手机网页上的仔猪腹泻词条及来源链接](docs/readme/web-disease.jpg)](docs/readme/web-disease.jpg) | [![手机网页上的药品搜索、分类和条目摘要](docs/readme/web-medicines.jpg)](docs/readme/web-medicines.jpg) | [![手机网页上的两轮问答、历史会话和查阅依据链接](docs/readme/web-ask.jpg)](docs/readme/web-ask.jpg) |

官网仅检索公开目录和已审核发布、全员可读的公共资料。即便登录的是兽医账号，官网也不会调取其猪场记录。会话按账号保存，本人可以跨设备继续、重命名和删除。未启用公共对话模型时，仍可查阅匹配资料。

> 科普内容和 AI 回答仅供参考。病例的专业确认、方案签发与复查由有权限的兽医完成。

## 角色与权限

| 身份 | 主要入口 | 可以做什么 | 权限边界 |
| --- | --- | --- | --- |
| 访客 | 官网 | 搜索疾病、症状、药品和别名，查看条目及原始出处 | 问答需登录 |
| 普通用户 | 官网、个人中心 | 自助注册、流式问答、管理本人会话、接受邀请 | 注册不分配猪场或管理权限 |
| 养殖人员 | 小程序、Web | 巡检、上报、补充材料、执行处置和防疫任务 | 限授权区域和获派任务，不能签发方案 |
| 兽医 | Web、小程序 | 接诊分流、建案、会诊、专业确认、处方及复查 | 按任职与病例授权访问，受邀会诊不取得主责权限 |
| 猪场管理者 | Web | 建场舍、管存栏、分配人员、跟进待办、管理库存和查看统计 | 限本场，管理权限不授予诊疗权 |
| 系统管理员 | Web 平台管理 | 管理账号、猪场、公共资料、模型和平台审计，复核管理交接 | 平台身份不自动获得场内业务权限，也不能代读个人问答 |

同一账号在不同猪场可以有不同分工。切换猪场后，服务端会重新校验成员关系、角色和责任区。可用演示账号 `demo_worker` 在主场和东区切换，比较养殖人员与管理者的菜单和数据范围。

## 功能清单

| 模块 | 已实现的业务操作 | 进一步了解 |
| --- | --- | --- |
| 猪场与人员 | 开场邀请、成员分工、兽医任职核验、猪场启停、管理交接 | [身份与工作区](docs/api/workspace.md) |
| 存栏与个体 | 场舍、栏位、批次、分栏存栏、转栏与出栏、历史更正、耳标与称重记录 | [存栏轨迹](docs/api/workspace.md#存栏轨迹) · [个体档案](docs/api/animals.md) |
| 巡检与异常 | 编排巡检、临时上报、照片补传、退回补充、重复核实、符合条件的上报撤销 | [现场工作](docs/api/field.md) · [接诊分流](docs/api/triage.md) |
| 临床协作 | 病例时间线、限时会诊、专业确认、方案版本、任务执行、复查结案 | [病例与会诊](docs/api/cases.md) · [执行反馈](docs/api/executions.md) |
| 处方与库存 | 处方独立复核、效期检查、实际用量登记、分批扣减、库存流水 | [处方](docs/api/prescriptions.md) · [出库规则](docs/api/prescription-inventory-linkage.md) |
| 防疫与预警 | 防疫计划与任务、完成情况、跨日健康信号与跟进 | [防疫](docs/api/prevention.md) · [健康信号](docs/api/health-signals.md) |
| 消息与审计 | 统一待办、改派、催办、交接、站内通知、设备管理、操作审计 | [消息中心](docs/api/workspace.md#消息中心与审计) · [外部提醒](docs/api/reminders.md) |
| 经营分析 | 3D 场区、养殖大屏、按场舍与栏位下钻、趋势对比、按权限导出 | [三维场区](docs/api/smart-farm.md) · [大屏](docs/api/digital-screen.md) · [分析](docs/api/advanced-analytics.md) · [导出](docs/api/exports.md) |
| 公共知识 | 疾病与药品搜索、科普文章、个人历史、逐行核验引用后流式输出 | [官网](docs/api/portal.md) · [文章](docs/api/articles.md) |
| 场内知识与 AI | 文档解析、质量报告、复核发布、混合检索、重排、引用问答和检索实验 | [知识库](docs/api/knowledge.md) · [问答](docs/api/answers.md) · [实验](docs/api/experiments.md) |
| 微信现场端 | 账号绑定与切场、待办定位、断网草稿与联网补传、临床协作、用药执行 | [小程序](docs/api/wechat.md) · [个人中心](docs/api/profile-miniapp.md) |

**几个容易忽略的业务细节**

- **撤销保留记录。** 仅原上报人可在首次接诊前撤销普通临时上报，必须填写原因。巡检关联和紧急上报仍交给兽医核实。
- **实际执行才扣库存。** 开方和复核不扣库存。执行人核对药品批次，登记实际用量，系统按批次出库。
- **断网后可以继续记录。** 小程序保留支持离线提交的草稿，联网后核对当前身份、猪场和任务状态再补传。正式签发、复查和结案在 Web 办理。

## 技术架构

| 目录 | 技术与职责 |
| --- | --- |
| [frontend](frontend) | Vue 3、TypeScript、Pinia、Vue Router、Element Plus、Tailwind CSS。ECharts 绘制趋势，Three.js 展示场区 |
| [miniapp](miniapp) | uni-app 微信小程序，覆盖登录绑定、切场、现场与临床工作、用药、防疫、档案和个人中心 |
| [shared](shared) | Web 和小程序共用的 TypeScript 代码，包含会诊授权检查。构建时需保留此目录 |
| [backend](backend) | Java 25、Spring Boot 4.1 [模块化单体](docs/engineering/decisions/0003-spring-boot-4.md)。按身份、猪场、健康、临床、医药、知识和 AI 划分模块 |
| [deploy](deploy) | Docker Compose 编排 PostgreSQL 17 + pgvector、Redis 7 和 MinIO。Flyway 管理数据库迁移，当前为 V97 |

### 资料如何进入回答

1. **解析与核对。** [JDocIndex](https://github.com/linyshdhhcb/JDocIndex) 0.1.1 以 Spring Boot Starter 内嵌运行。上传 PDF、Word、表格或 Markdown 等[支持的文件](docs/api/knowledge.md#支持的入库格式v74)后，系统保存原件、分块和质量报告，供复核人员比对。
2. **复核与发布。** 上传的资料通过专业复核并发布后才能用于问答。工作台按「仅公共」「公共和本场」「病例辅助」限定可用资料和模型，支持关键词与向量混合检索、重排和引用回查。
3. **生成与回查。** 官网只使用公共范围，连续追问在本地参考最近四轮仍有效的公开来源。生成时逐行校验引用。模型不可用或输出不完整时，退回资料查阅。离线索引可在本机处理，启用外部模型后会产生网络请求，可能计费。

### 多人同时操作时会发生什么

| V96 隔离环境实测 | 结果 |
| --- | --- |
| [64 个独立账号在同一猪场持续读写](docs/engineering/v96-perf64.md) | 优化前后整体 P95 响应时间从 1,135.7 ms 降到 134.2 ms |
| [64 名兽医同时接诊同一条异常](docs/engineering/v96-contention.md) | 1 人接诊成功，其余 63 人收到版本冲突，只产生 1 条首次接诊事件 |
| [同一承办人并发重试 64 次](docs/engineering/v96-contention.md) | 相同请求使用同一幂等键，64 次返回成功，只写入 1 次 |
| [改派、病例接收重试和平台确认](docs/engineering/v96-queue.md) | 同样 70 轮请求合计耗时从 39.44 秒降到 8.58 秒 |

以上为各报告记录的本地对照结果。硬件、数据量与请求节奏会影响结果，生产容量需按实际负载测量。

## 本地启动

以下命令在 **Windows、PowerShell 7.2+** 下从仓库根目录运行。准备 JDK 25、Maven 3.9、Node.js 24、npm 和 Docker Compose V2，确认 `JAVA_HOME` 指向 JDK 25。本分支为 `v2`，旧版保留在 `master`。

```powershell
git clone --branch v2 https://github.com/linyshdhhcb/PigHealthSmartMedicine.git
Set-Location PigHealthSmartMedicine
npm --prefix frontend ci
```

**体验演示数据选 A，自己建场选 B。** 后端启动成功后即可[打开 Web](#打开-web)。已有环境请先核对 `DB_URL` 并备份，后端启动会自动迁移目标库。

### A　体验双场演示

[双场四角色演示指南](deploy/demo-browser-v96.md#默认快速导入)提供完整导入命令和数据核验步骤。快照兼容 V97，含 **2 个猪场、502 头存栏、25 份巡检、26 条异常、12 个病例、13 篇文章和 45 条未办工作**。快照以演示当天为准，部分工作后续可能逾期。

- **已有演示库**，在新终端设置原库的 `DB_URL` 和 `INDEX_DIRECTORY` 后执行 `./scripts/dev.ps1`，跳过导入。
- **首次体验**，在新终端运行下方命令启动依赖，再按[默认快速导入](deploy/demo-browser-v96.md#默认快速导入)创建独立空库、迁移、导入、核验并重启后端。**不要设置首个管理员、运行其他种子脚本或覆盖已有库。**

```powershell
# 首次准备与 dev.ps1 相同的本地随机凭据，保留已有配置
if (-not (Test-Path -LiteralPath deploy/.env)) {
    Set-Content -LiteralPath deploy/.env -Encoding ascii -Value @(
        "DB_PASSWORD=$([guid]::NewGuid().ToString('N'))",
        "MINIO_PASSWORD=$([guid]::NewGuid().ToString('N'))"
    )
}
if (Get-Command docker-compose -ErrorAction SilentlyContinue) {
    docker-compose -f deploy/compose.yaml up -d --wait
} else {
    docker compose -f deploy/compose.yaml up -d --wait
}
if ($LASTEXITCODE) { throw '依赖启动失败，请检查本机 Docker 与端口占用' }
```

### 本地四角色演示账号（可选）

以下账号仅供回环地址上的本地演练，禁止对外开放。登录后选择主场 `DEMO_LOCAL`，系统管理员进入平台空间。

| 账号 | 角色 | 初始密码 |
| --- | --- | --- |
| demo_admin | 系统管理员（平台） | 123.123 |
| demo_manager | 演示猪场管理者 | 123.123 |
| demo_vet | 演示猪场兽医 | 123.123 |
| demo_worker | 演示猪场养殖人员 | 123.123 |

### 四角色联动演示

| 登录账号 | 可以直接体验的工作 |
| --- | --- |
| `demo_worker` | 在「健康巡检」继续「留栏组 · 早班水线回访」。切换到 `QY-EAST`，查看东区的 118 头存栏与分群记录 |
| `demo_vet` | 从「接诊队列」跟进待接诊异常，或在「病例与会诊」复查灰耳标 27 的卡扣事件 |
| `demo_manager` | 从「消息中心」查看待分派异常，在「存栏流水」核实历史更正，或进入智慧养殖大屏 |
| `demo_admin` | 在「文章管理」对比草稿、已发布和已撤回内容，查看公共目录的审核与发布进度 |

双场快照另含兽医 `demo_consult`，初始口令与 `demo_vet` 相同，可用于交接和独立复核。需要从今天开始计算时限时，参见[按当天时间重新演练](deploy/demo-browser-v96.md#按当天时间重新演练)。

<details>
<summary>其他演练方式 · 仅创建演示账号，或构建 84 头的小型样例</summary>

请另外使用专用的本地空库。迁移成功后，单独运行以下命令创建演示账号和基础场舍。此时兽医与养殖人员仅授权演示一舍，尚无业务记录。

```powershell
pwsh -NoProfile -File scripts/seed-demo.ps1 -ConfirmLocalDemo
```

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

需要重现 [V92 基础快照](deploy/demo-browser-v92.md)时按对应指南使用 `-BaselineOnly`，不要叠加多套样例。

</details>

### B　从空库开场

首次在空账号库启动前，在当前终端设置平台管理员账号和密码。账号使用 3–64 位字母、数字或 `_.@+-`，密码至少 12 个字符、最多 72 个 UTF-8 字节。没有内置密码。已存在账号时不会覆盖凭据，后续启动直接运行开发脚本即可。

```powershell
$env:PIGHEALTH_ADMIN_LOGIN = Read-Host '管理员账号'
$env:PIGHEALTH_ADMIN_PASSWORD = [System.Net.NetworkCredential]::new('', (Read-Host '管理员密码' -AsSecureString)).Password

try { ./scripts/dev.ps1 } finally {
    Remove-Item Env:PIGHEALTH_ADMIN_LOGIN,Env:PIGHEALTH_ADMIN_PASSWORD -ErrorAction SilentlyContinue
}
```

首次运行 `./scripts/dev.ps1` 会自动生成仅含两项随机密码的 `deploy/.env`。需要手动配置时，可在首次启动前复制 [环境模板](deploy/.env.example) 到 `deploy/.env`，填写两个不同的随机密码。已有文件只追加缺项，保留与数据卷配套的原密码，不要提交。

[启动脚本](scripts/dev.ps1) 只加载模板支持的后端参数和模型别名密钥。每行一个 `名称=值`，注释单独成行，JSON 用单引号包裹，不执行变量替换。数据库和 MinIO 密码取文件值，其余非空进程变量优先。未填的可选项使用 [后端默认配置](backend/pighealth-boot/src/main/resources/application.yml)。[模型配置](docs/api/models.md) 修改后需重启。Compose 仅启动依赖，单独运行 JAR 时由部署环境注入变量。

后续可直接运行 `./scripts/dev.ps1`。已用 `mvn -f backend/pom.xml -Pqa-verify clean verify` 构建且源码无变动时，可用 `./scripts/dev.ps1 -SkipBuild` 复用构建包。

打开 Web 后，管理员先在「账号管理」创建首任管理者账号，再到「猪场管理」登记猪场并指定该账号。本人用一次性验证码激活账号，在「处理邀请」输入入场邀请码。入场后依次建舍、建栏、建批次、录入分栏存栏，再邀请成员并指定责任区。详见[从空库开场](docs/api/workspace.md#从空库开场)。

### 打开 Web

确认[后端健康检查](http://127.0.0.1:18080/api/health)可访问，另开终端，在仓库根目录运行下列命令。开发服务器默认把 `/api` 转发到本机 18080 端口。

```powershell
npm --prefix frontend run dev -- --host 127.0.0.1
```

| 本地入口 | 用途 |
| --- | --- |
| [官网](http://127.0.0.1:5173/) · [疾病百科](http://127.0.0.1:5173/diseases) · [药品查询](http://127.0.0.1:5173/medicines) | 无需登录，直接查阅 |
| [注册](http://127.0.0.1:5173/register) · [登录](http://127.0.0.1:5173/login) · [智能问答](http://127.0.0.1:5173/ask) | 系统已有启用的管理员后可注册普通账号。启用生成回答还需配置公共对话模型 |
| [工作台](http://127.0.0.1:5173/workspace) | 登录后选择猪场或平台空间，按授权进入业务功能 |
| [连接检测](http://127.0.0.1:5173/health) · [原型](http://127.0.0.1:5173/prototype) · [图标图鉴](http://127.0.0.1:5173/icons) | 本地开发与设计检查 |

端口以终端实际显示为准。按 Ctrl+C 分别停止前后端。确认其他实例不依赖这些服务后，可执行 `docker-compose -f deploy/compose.yaml down` 停止依赖并保留数据卷。使用 Compose 插件时将 `docker-compose` 换成 `docker compose`。

<details>
<summary>查看 Web 登录页截图与部署提示</summary>

[![牧知 Web 登录页，支持账号登录、注册与激活](docs/readme/web-login.jpg)](docs/readme/web-login.jpg)

- 部署 Web 时使用同源 HTTPS，配置 `PIGHEALTH_WEB_ORIGIN`。历史路由回退到 `index.html`，保留 `/api` 独立转发。Web 会话固定 8 小时有效，刷新后重新验证服务端会话。详见[安全会话](docs/api/workspace.md#接口速查)。
- 在平台[模型配置](docs/api/models.md#官网公开问答)中探测并启用公共范围的对话模型。官网问答要求兼容 SSE 流式响应，代理须关闭缓冲和缓存，多实例需将停止请求路由到原进程。
- [个人中心](docs/api/profile.md)的邮箱验证、[外部提醒](docs/api/reminders.md)和[微信一次性待办提醒](docs/api/wechat-once.md)默认关闭，按需单独配置。

</details>

### 微信小程序

1. 使用与服务端一致的微信 AppID，核对 [小程序工程配置](miniapp/src/manifest.json)。通过后端私有环境变量或本地 `deploy/.env` 同时设置 `PIGHEALTH_WECHAT_APP_ID` 与 `PIGHEALTH_WECHAT_SECRET`，重启后端。环境变量优先。仅体验 Web 时两项均可留空。
2. 在 `miniapp/.env.local` 设置 `VITE_API_ORIGIN` 为已登记的 HTTPS 服务源地址，不含 `/api/v1`。小程序内不要放入微信密钥。
3. 构建后将 `miniapp/dist/build/mp-weixin` 导入微信开发者工具，按[微信现场端说明](docs/api/wechat.md)绑定已有账号并选择已获授权的猪场。

```powershell
npm --prefix miniapp ci
npm --prefix miniapp run build
```

## 开发与验证

在前后端和小程序依赖就绪后，可按模块执行。默认后端测试包含真实文本解析，数据库联测需要另行配置。

```powershell
mvn -f backend/pom.xml clean verify

npm --prefix frontend run test:architecture
npm --prefix frontend run test:session
npm --prefix frontend run test:rich-text
npm --prefix frontend run test:attachment
npm --prefix frontend run test:ingestion-detail
npm --prefix frontend run build

npm --prefix miniapp test
npm --prefix miniapp run build
```

<details>
<summary>本地完整验收与浏览器回归</summary>

按[验收环境说明](docs/engineering/ACCEPTANCE.md)准备两个独立测试库和隔离 MinIO，在 Git 工作区执行下列命令。常规回归读取 DB_URL，联测使用同一 PostgreSQL 实例上的另一个库。请将示例库名替换为本次专用库名。

```powershell
pwsh -NoProfile -File scripts/verify-local.ps1 -RaceDatabase muzhi_qa_race_example
```

如只验证数据库迁移和 HTTP 接口，在单独终端配置好专用测试库的 `DB_URL`、`DB_USER`、`DB_PASSWORD` 和隔离对象存储后，设置 `$env:PIGHEALTH_DB_TEST = 'true'` 再执行后端验证。测试会写入数据，请勿使用日常开发库、演示库或生产库。

[官网浏览器回归](docs/api/portal.md#内容维护与验收) · [现场业务](docs/engineering/v96-field-browser.md) · [临床协作](docs/engineering/v96-clinical-browser.md) · [管理端](docs/engineering/v96-management-browser.md) · [平台端](docs/engineering/v96-platform-browser.md) · [微信回归](docs/engineering/v96-wechat-regression.md)

</details>

<details>
<summary>数据库 V97、旧版升级与运行配置</summary>

本机默认端口为 PostgreSQL `15432`、Redis `16379`、MinIO `19000` 和控制台 `19001`。开发脚本使用 `qa-verify` 目录隔离编译产物，复制到 `target/dev-runtime.jar` 运行。

V97 新增官网个人会话和问答记录。升级前备份并在隔离副本验证。每个 JDocIndex 本地索引目录只允许一个写入实例，多个本地环境应分别指定 `INDEX_DIRECTORY`。可按[批量登记](docs/api/knowledge.md#已许可语料批量登记)导入已许可资料。模型端点、预算与本地凭据见[模型配置](docs/api/models.md)。

V93–V96 新增猪场启停申请与普通交接、现场时间和出栏分类、跨日预警、资料续审与排序对照、档案纠错。现有部署升级前先备份，原数据库结构与增量说明见[数据库设计](docs/database/database-design.md)。

V92 扩展异常状态约束，保留已撤销上报。启动新版后端会自动迁移目标库，请先确认连接并备份。以下结构资料对应 V91 基线。

[九域 ER 图与升级回退步骤](docs/database/v91-domains.md) · [触发器与函数](docs/database/v91-triggers.md) · [结构取舍](docs/engineering/decisions/0002-database-boundaries.md)

从 V88 升级前请先备份并在隔离副本验证，停用旧实例后再迁移。V90 移除方案头四个重复字段，旧包不能与新库混用。升级后在副本运行 [只读核查](scripts/check-schema-v91.sql)。

[同场 64 人持续读写](docs/engineering/v96-perf64.md)和[并发与页面性能报告](docs/engineering/v96-performance.md)记录了优化对照及隔离环境复跑方法。后端为新建的应用池连接设置 `jit=off` 和 `join_collapse_limit=4`，不修改 PostgreSQL 全局配置。若需比较大型统计查询，可在隔离实例把 `spring.datasource.hikari.connection-init-sql` 设为 `SET jit = DEFAULT; SET join_collapse_limit = DEFAULT`，重启该实例后复测。已自定义连接初始化语句的部署应先检查实际生效值。

</details>

<details>
<summary>隔离库备份与告警检查</summary>

仅在本机隔离环境使用 Python 3.11+ 和项目 PostgreSQL 容器。建议空闲时每日创建一次，每小时检查一次，连续运行环境可由已有调度器调用以下命令，示例库名须换成实际 QA 库。脚本不会注册系统任务、连接生产库或自动删除快照。

```powershell
python scripts/qa_backup.py create --database muzhi_qa_series_2612
python scripts/qa_backup.py check --database muzhi_qa_series_2612 --hours 26
python scripts/qa_backup.py monitor --database muzhi_qa_series_2612 --hours 26
python -B scripts/test_qa_backup.py
```

命令仅输出 UTC 时间、组件名与状态。非零退出时检查缺失、过期、摘要不符或备份工具错误。快照位于当前账号 LOCALAPPDATA 下的 Muzhi/qa-backups 或用户主目录同名子路径，含隔离库数据，请限制本机访问并按需清理。创建时使用 pg_restore --list 核对目录，检查时核对最新快照摘要和时效。摘要不提供防篡改保证。

monitor 同时检查 127.0.0.1 的 18080 端口和备份，任一异常返回非零退出码，可由本机调度器每五分钟检查。只输出组件、状态和 UTC 时间，不跟随重定向。未自动安装调度任务。实际恢复和 MinIO 对象回读使用 [隔离恢复演练](scripts/restore-drill.py)，它重新获取联测库快照。上面的数据库快照不含对象内容。服务存活可通过本机 GET /api/health 核对，数据库、文件服务和模型可用性需独立验证。

</details>

<details>
<summary>Codex 项目工具</summary>

在受信任的仓库根目录启动 Codex。[项目技能与来源](.agents/SOURCES.md) 随 Git 分发。[项目级 MCP 配置](.codex/config.toml) 只对本项目生效。已有会话未列出新工具时重新打开项目。用 `codex mcp get context7` 和 `codex mcp get pighealth_postgres` 核对配置。

- Context7 连接远程文档服务，仅发送公开的库名和技术问题，避免发送项目源码、业务数据或密钥。
- Postgres MCP Pro 使用 Docker、固定镜像摘要和 restricted 模式。先启动本项目的 PostgreSQL。首次使用新开发库时，在仓库根目录执行 `./scripts/setup-postgres-mcp.ps1` 一次。已有本地凭据时无需重复运行。首次启动 MCP 时 Docker 需要能获取镜像。
- 本地凭据位于 Git 忽略的 `.codex/postgres.local`，与开发库数据卷配套。只读角色可查询 public 中已有表及后续由 pighealth 创建的表。仅限本地开发数据。脚本不会覆盖已有文件或角色。禁止将连接串复制到提交或日志中。

</details>

## 文档导航

| 想了解 | 推荐阅读 |
| --- | --- |
| 产品设计 | [产品需求](docs/product/PRD.md) · [角色权限](docs/product/user-roles.md) · [业务流程](docs/product/business-flows.md) · [功能清单](docs/product/feature-list.md) · [菜单结构](docs/product/menu-structure.md) |
| 界面与品牌 | [UI/UX 规范](docs/design/ui-ux.md) · [牧知图标与预览](docs/design/icons.md) |
| 架构与实现 | [系统架构](docs/architecture/system-design.md) · [数据库与 ER 图](docs/database/database-design.md) · [HTTP API 与事件流](docs/api/api-design.md) · [RAG 架构与评估](docs/architecture/rag-design.md) |
| 接续开发 | [开发指南](AGENTS.md) · [进度与交接](docs/engineering/STATUS.md) · [架构决策](docs/engineering/decisions/README.md) · [验收记录](docs/engineering/ACCEPTANCE.md) |

产品和设计文档包含规划内容，具体操作及权限以[分模块接口说明](docs/api)和当前代码为准。

## 开源许可与知识资料

软件代码采用 [MIT 许可证](LICENSE)。[生猪健康知识资料](docs/pig-health-knowledge/github-ready/README.md)中的论文、手册与法规正文按各自的许可和法律属性使用，见[第三方许可与署名](docs/pig-health-knowledge/github-ready/THIRD-PARTY-NOTICES.md)。其余完整本地语料仅保留官方来源链接。
