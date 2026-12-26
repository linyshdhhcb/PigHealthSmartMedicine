# 牧知 V2 安全检查与回归记录

2026-12-26 · Windows 本地 · 分支 `v2` · 初始提交 `43cd983` · 最终验证基线 `48e54f8` 加工作区修复

## 结论

完成本地源码控制核对、依赖和凭据检查、修复、离线测试与构建。**尚不能据此放行生产。** 优先处理服务端依赖公告并补跑隔离数据库、MinIO 和浏览器回归。已复现的是合成测试中的控制缺口，没有据此推定真实数据泄露、实际攻击或生产环境状态。

[逐项依赖清单](security-dependencies-20261226.csv)包含升级前后的所有匹配，按组件和公告编号去重，共 134 组。53 组复扫不再匹配，81 组仍匹配，涉及 80 个公告编号。严重性沿用本地 Trivy 数据库。应用层修复按业务影响排序，没有足够可利用性证据的项目不赋 CVSS 分数。

## 范围与方法

- `linyi-app-security` 路由选择全项目、依赖、修复、加固、回归五种模式。按授权主体、当前猪场、对象、动作、状态和拒绝后副作用核验。参考 [OWASP ASVS 5.0.0](https://asvs.owasp.org/) 的 1.2.4、3.4.4、5.2.1–5.2.3、8.2.1–8.2.2。SQL 参数绑定按 1.2.4 核对。只覆盖有证据的控制，不作全标准认证。
- 9 个 Maven 子模块、Vue Web、uni-app 微信小程序、共享逻辑、部署清单与脚本。共识别 38 个 RestController、208 处 HTTP 方法映射注解、55 份 Mapper XML、721 条映射语句、91 份迁移和 10 处定时注解。静态计数不能替代逐接口动态验收。
- 边界包括密码和微信登录、口令重置、Cookie/Bearer、登录后个人空间和场内空间、平台与猪场分权、审批和执行、离线回执、知识原件和发布版本、检索与模型、邮件和微信提醒。外部服务只核对仓库配置及既有控制，使用合成夹具，不发真实消息。
- 代码复核覆盖主要控制路径与本批变更。另一名代理独立复核知识库、AI 与客户端差异，已补全模型正常返回值、空 error、身份类型断言。未进行人工独立审计、线上探测、生产配置变更或 CI/CD 改动。

## 确认并处理的控制问题

| 优先级 | 证据与处理 | 回归依据 |
|---|---|---|
| 高 | Web 统一请求入口曾允许在身份未确认时发出业务请求。现在重验期间只允许等候同范围读取，拒绝写入、附件和事件流；身份变化取消迟到响应。保留公开的密码重置。 | `frontend/tests/session.test.mjs` 覆盖未登录、重新验证、重试、退出、切换账号和切场 |
| 高 | 小程序异步回执核对后缺少最后一次范围检查。现在在删除草稿或接受回执前重新核对状态，失效时保留原范围待核记录。 | `miniapp/tests/outbox.test.mjs` 验证撤权、切场、回查与不重复提交 |
| 高 | 异步问答改写前、最终提交时的授权复核不完整。改写前复核读权限，写回答和引用前重新比对历史可见性、业务事实和证据版本。 | `AnswerWorkerAccessTest` 覆盖合法回答、会话失效、未发布、替换版本、历史不可见 |
| 高 | 入库曾接受不属于本任务的输出或不合规元数据。现约束临时输出根、实际路径、链接、扩展名、单文件读取量、分块数、重复键、尾随内容、空白 ID 和整数范围。失败不写入审核产物。 | `IndexWorkerBoundaryTest`、`EmbeddedIndexTest` 包含真实 JDocIndex 处理合成文本 |
| 中 | 有效 Cookie 显式退出时缺少会话编号也能执行。现在缺失或不一致返回 409，保留登录替换、失效退出幂等和 Bearer 契约。 | `ApiSecurityControlTest` 已运行；`WebCookieSessionTest` 已补真实会话用例，待隔离数据库 |
| 中 | 知识上传曾在校验前读取完整文件。现在先检查声明大小，再按 8 MiB 上限加一个判定字节读取，核验实际长度、文件格式和访问范围。 | `KnowledgeFileAccessTest` 覆盖错误大小、成功上传、拒绝读取和客户端构造 |
| 中 | 向量与重排曾接受携带显式错误的部分模型结果。现在与对话统一拒绝非空 error，保留无 error 和 JSON null 的成功处理，不返回供应商内部详情。 | `ModelBoundaryTest` 核验跨场拒绝、正文、向量和重排结果 |
| 中 | Web 对身份、个人资料和异常 JSON 校验不完整。补齐类型、归属和版本校验，两端共享受限 PNG 头像检查，错误 JSON 不阻断 401 会话清理。 | Web 会话和小程序资料测试 |
| 加固 | 登录、微信、重置、邀请、个人资料、邮件验证码请求的诊断字符串统一脱敏。API 在原有 no-store 和请求标识基础上补充 nosniff、no-referrer 和 SAMEORIGIN。未观察到实际凭据泄露。 | `ApiSecurityControlTest` 验证 JSON 往返、脱敏与 7 个响应状态 |

### 业务审查中确认的三项控制

依据[业务审查](../product/business-completeness-v92.md)中的既有规则补充验收。以下为本批处理结果，原审查文档保留历史口径。

| 编号 | 已落实的行为 | 验证范围 |
|---|---|---|
| C03 | 共享候诊的值班兽医可接手。转交只允许当前责任兽医发起。 | `TriageTransferAccessTest` 修复前 2 项失败，修复后 9 项通过。拒绝路径不写业务、成功回执和成功审计。真实排班、锁和通知触发器待验。 |
| K12 | 抽检加锁后、发布、回退、重建和最终切换时按 V86 的北京时间期限复核。截止日当天有效。最终写入失败抛出异常，阻断提交。 | `KnowledgePublicationExpiryTest` 修复前 6 项失败，修复后 10 项通过。包含 MyBatis 语句展开与服务替身。实际跨日事务回滚待验。 |
| K40 | 历史知识引用增加可选 `expired`，保留原有归档标记和授权回查。新病例草稿必须核对原回答全部知识引用的有效发布版本和构建，最终写入时再核对。到期返回 409 EVIDENCE_CHANGED。仅业务事实的正常草稿仍可提交。 | `AdoptionEvidenceTest` 修复前 1 项失败，修复后 4 项通过。SQLite 内存夹具对投影后的查询做 3 组关联、5 组写入、4 组日期检查，使用受控可见集与固定日期，未执行 PostgreSQL 专用函数。`FarmAccessTest.mixedEvidence` 已追加真实到期切换用例，等待隔离库。 |

Chrome 以合成接口加载构建后的 Web 静态资源，在 1366 和 390 像素下验证过期提示、历史原文、确认禁用、无写入与无页面横向溢出。首次因静态夹具 MIME 类型错误超时，修正夹具后复测成功。小程序以页面脚本验证。更新了[问答契约](../api/ai.openapi.yaml)并解析确认新增字段类型。

## 已核对的既有防线

| 领域 | 源码或可执行证据 | 尚未核实 |
|---|---|---|
| 身份与审计 | `IdentityService` 使用 BCrypt，校验密码字节长度。重置挑战加锁、使用后清空并撤销原会话。`WebSessionCookie` 设置 HttpOnly、Strict、HTTPS Secure、固定过期和写入同源校验。`FailureAudit` 取已验证身份和路由模板。 | 多实例登录限流效果、生产反代 TLS、真实账户生命周期 |
| 猪场与数据库 | `Access`、`AccessMapper.xml` 校验有效会话、场、上下文版本和成员授权。枚举读写场景验证拒绝时无业务读取。所有业务 Mapper XML 未检出美元花括号直接替换。 | 实库对象权限、视图约束、并发锁、回滚、所有查询的行级隔离 |
| 流程与库存 | `Access.command` 按主体和幂等键核对请求摘要，`FieldStore` 核对场、人员与客户端事件。核对撤销、接诊、审批、报表授权和库存路径。`PrescriptionInventoryAccessTest` 覆盖 65 组合成输入，拒绝时不访问批次或记账，成功只扣一次。 | 并发接诊、双场实库重放、正文与真实对象存储恢复 |
| 数据与外部集成 | 富文本和附件沿用受限渲染，SMTP 启用时有超时和主机校验。Compose 的 PostgreSQL、Redis、MinIO 映射均声明回环地址。 | 容器镜像内容、服务实际监听、生产 CSP/HSTS、消息送达、供应商行为 |

## 工具记录

| 调用 | 实际结果 |
|---|---|
| `node route.cjs`，本机控制矩阵与属性组合测试指引 | 路由执行成功。PATH 初始未识别三项扫描器，后续用绝对路径执行。 |
| Gitleaks 8.30.1，`git --log-opts="--no-ext-diff --no-textconv HEAD" --no-banner --redact=100` | 初轮 Git 读取中断，仅处理 94 个提交。进程内启用 Git 长路径并关闭外部差异转换后复跑。最终 HEAD 可达 423 个提交，422 个有内容的提交完成扫描，1 个为空根。退出 1，命中 1 条。未扫描其他分支。 |
| Gitleaks 8.30.1，`dir --no-banner --redact=100` | 当前 Git 跟踪和未忽略新增文件的独立快照，退出 1，命中同一处。核对 `WechatReminders.java` 的运行时密钥对象构造及原提交，规则 `generic-api-key` 将变量赋值误判为硬编码。保留告警，未加白名单。 |
| Trivy 0.77.0，`fs --include-dev-deps --list-all-pkgs` | 退出 0，识别 10 份 POM、2 份 npm 锁。POM 原始匹配 526 → 202，含各模块重复依赖。Web 锁 266 个包、0 条匹配，小程序 556 → 582 个包、43 → 29 条匹配。 |
| Trivy 0.77.0，`rootfs --list-all-pkgs` | 初次以 fs 指向 JAR 识别 0 份语言文件，弃用该结果。改用 rootfs 检查重新打包的 BOOT-INF/lib，退出 0。升级前 139 个 JAR、149 个包、90 条匹配。最终 134 个 JAR、144 个包、52 条匹配。 |
| Semgrep 1.190.0，`scan --metrics=off --disable-version-check --config spring-baseline.json --json` | 主程序与核心版本可读。原调用未完成，改用独立临时设置和显式输入后退出 2，核心报 `Permission denied socketpair`。未取得有效 Semgrep 结果。单独使用 Python 对 YAML 原文执行 15 条本地正向正则，0 条直接匹配。规则针对扁平属性，另核对了嵌套 YAML、8/9 MiB 业务限制和自定义 Cookie 源码。 |
| `docker-compose --env-file <空文件> -f deploy/compose.yaml config --quiet` | 独立 Compose 命令配合进程内合成变量退出 0；插件形式不可用。Docker 引擎访问受限。8 个 PowerShell 脚本语法检查通过。 |

**本机扫描器恢复情况。** 原安装目录中的 Gitleaks 和 Trivy 文件拒绝读取及启动，原生命令没有退出码。安装包重取因 DNS 限制未完成。使用用户复制的两份程序，对照安装时保存的 SHA-256 逐一校验并确认版本。两项实际扫描均在副本完成。未修改原始文件 ACL、杀毒设置、用户 PATH 或全局 Git 配置。临时目录清理后副本可能失效。

Trivy 使用本机数据库，漏洞库更新于 2026-12-26 01:21 UTC，Java 库更新于 01:02 UTC。全程使用 `--offline-scan --skip-db-update --skip-java-db-update --skip-check-update --disable-telemetry --skip-version-check --scanners vuln`，输出 JSON 在本地汇总。工具退出 0 仅表示命令完成。没有上传仓库、密钥或扫描结果。未扫描被 Git 忽略的环境文件、用户索引和业务数据卷。

## 依赖处置与剩余风险

| 优先顺序 | 处理结果和适用性 |
|---|---|
| 1 · 服务端 | JAR 仍匹配 14 条严重、18 条高危、17 条中危、3 条低危。优先处理 Tomcat 10.1.54、Spring Web MVC 6.2.18、Boot 3.5.14 和 Netty 4.1.133。仓库有 SSE，但未等同认定公告涉及的具体路径可利用。容器认证模式、TLS 路由和网关实际配置需独立核验。当前离线缓存缺少对应同系列修复组合，未强制跨主版本升级。 |
| 2 · 小程序 | 剩 1 条严重、10 条高危、16 条中危、2 条低危。严重匹配在开发依赖 Vite 5.4.21。保持开发服务仅在可信本机使用。DCloud、Vue、编译器和插件需联合升级验证。不能把锁文件中的开发依赖直接等同于微信运行包。 |
| 3 · 清单差异 | JAR 独有 MyBatis 内嵌 OGNL 的 1 条公告，POM 独有邮件 starter 的 1 条公告。小程序两个 esbuild 版本匹配相同公告。CSV 合并相同组件和编号，保留版本与证据来源。Web 有 6 条 WASM 工具内嵌锁条目无单独下载地址和完整性字段，未独立验证这些内嵌包。 |
| 4 · 环境与回归 | 使用隔离 pgvector、空白普通 QA 库和并发库、隔离 MinIO 后，依照[本地验收](../../scripts/verify-local.ps1)复测。优先覆盖跨场、会话撤销、库存并发、失败回滚、知识存取，以及浏览器选图返回前台时的身份重验。 |

已升级 Jackson Core/Databind 2.21.8、Logback 1.5.38、Log4j 2.25.5、Commons Lang 3.18.0、PostgreSQL JDBC 42.7.14、Netty 4.1.133、MinIO 8.6.0、Guava 33.7.2-jre、Bouncy Castle 1.85、Snappy 1.1.10.9、Commons Compress 1.28.0。MinIO 的 OkHttp 5 需要 Maven JVM 发行包，补齐 okhttp-jvm 5.1.0 和 Kotlin 2.2.21。首次编译缺少 JVM 类，42.7.15 对当前 Maven 镜像也不可离线解析，调整后通过。小程序仅更新 Vite 和 Sharp 至 5.4.21、0.35.6 及配套锁，保留 DCloud 和 Vue 固定约束。离线复扫仍有匹配的组件详见 CSV。

## 回归结果

| 检查 | 通过 | 失败 | 跳过或边界 |
|---|---:|---:|---|
| JDK 25.0.2、Maven 3.9.6，`mvn -o -f backend/pom.xml -Pqa-verify clean verify`，附下方测试代理参数 | 82 | 0 | 82 项条件跳过，合计 164 项 |
| `node --experimental-transform-types --test frontend/tests/*.test.mjs` | 76 | 0 | 0，含单独复测的 21 项会话测试 |
| `npm --prefix miniapp test` | 136 | 0 | 0，使用新锁 |
| `python -B -m unittest discover -s scripts -p "test_*.py"` | 5 | 0 | 0，合成备份和演示脚本保护用例 |

- 上表实际通过 299 项，不累计重复运行。另有 4 个 IT 类的 8 项未运行，不计入 82。包括 ConcurrentClaimIT、CrossFarmIT、MobileReplayIT 和 StorageRestoreIT。未将既往交接记录算作本次通过。
- 未开启数据库和采集开关。本机 PostgreSQL 16 缺少迁移所需 vector 扩展，Docker 引擎访问被拒。没有使用日常库代替。真实浏览器多标签、微信真机、真实数据库事务、对象存储、实际模型与消息送达未验证。
- 初轮 Mockito 自附加未完成。验证使用已缓存的测试代理参数 `"-DargLine=-javaagent:$HOME\.m2\repository\org\mockito\mockito-core\5.17.0\mockito-core-5.17.0.jar"`，仅作用于本次测试进程。使用 qa-verify 隔离输出，保留现有开发运行包。
- 修复前分轮合成测试曾出现 Web 8 项、小程序 2 项、API 与响应头 9 项、知识与 AI 10 项断言失败。追加身份类型及空白分块 ID 两个负例时分别先失败 1 项，修复后复测通过。断言数不能换算为独立漏洞数量。
- Node 24.16.0、npm 11.13.0。两端 `npm --prefix <目录> run build` 均通过，Web 有分块超过 500 kB 的警告。小程序规范锁先在临时副本完成离线 npm ci、测试和构建，再同步工作区依赖复测。首次单独从错误目录启动小程序夹具出现路径错误，使用项目命令通过。
- 首次 JAR 提交号检查遇到并行提交。按更新后的 HEAD 重建，`scripts/check-boot-package.ps1 -OutputRoot target/qa-verify` 校验版本信息及全部 91 份迁移成功。二次打包的 8 个本项目模块哈希变化，已重新扫描最终构件。
- 仅处理本批文件，保留原有处方和数据库设计文档修改。已核验 Git 身份。当前会话对 .git 只读，暂存失败，未创建提交或推送。
