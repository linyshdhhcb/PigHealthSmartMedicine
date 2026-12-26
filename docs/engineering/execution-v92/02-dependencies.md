# 第 02 批 · 依赖风险处置

## V96 小程序补充复扫（2026-12-27）

[微信编译链专项](../v96-vite-upgrade.md)已将 Vite 升到 6.4.6，原两项严重和高危匹配均消除。含开发依赖的小程序锁文件解析 587 个包，剩余中危 5 条和低危 1 条。Web 266 个包零匹配，实际后端 JAR 147 个包剩余中危 1 条。三端合计 7 条。当前 DCloud 插件仍需项目级版本覆盖，适配范围、回退方式和实测限制见专项记录。

## V96 首轮升级后复扫（2026-12-26，历史记录）

同一离线 Trivy 库复扫实际打包的 `BOOT-INF/lib` 以及两份 npm 锁文件，计入开发依赖。没有上传代码、依赖清单或用户数据。对比的是上轮 27 条离线结果，早期 CSV 按另一口径统计，保留作历史资料。

| 检查对象 | 解析包数 | 严重 | 高危 | 中危 | 低危 |
| --- | ---: | ---: | ---: | ---: | ---: |
| 后端 JAR | 147 | 0 | 0 | 1 | 0 |
| Web | 266 | 0 | 0 | 0 | 0 |
| 微信小程序 | 581 | 1 | 1 | 12 | 2 |
| 合计 | 994 | 1 | 1 | 13 | 2 |

- 之前 9 条严重和高危中有 7 条不再匹配。Spring Boot 4.1.3、Spring Framework 7.0.11、Tomcat 11.0.30 和 MyBatis-Plus 3.5.18.1 的选择及 Jackson 兼容措施见[决策记录](../decisions/0003-spring-boot-4.md)。初次升级时又发现默认 Tomcat 的严重匹配，统一更新至 11.0.30 后复扫未再命中。JAR 仍有内嵌 OGNL 的中危匹配。
- 小程序统一 Vue 与服务端渲染包到 3.5.48，旧版渲染器高危匹配消失。Vite 5.4.21 仍命中 CVE-2026-140097（严重）和 CVE-2026-112942（高危）。本次离线库列出的最低共同修复版本是 6.4.6。现用 uni-app 插件声明 `vite ^5.2.8`，配套 Vue、JSX、legacy 插件也未声明兼容 Vite 6。没有强制覆盖版本、排除开发依赖或修改扫描规则。
- [小程序 Vite 配置](../../../miniapp/vite.config.ts)拒绝启动 HTTP 开发和预览服务，微信调试沿用 `npm run dev:mp-weixin` 的监听编译。运行 `npm --prefix miniapp test` 可复核[两项配置测试](../../../miniapp/tests/vite-config.test.mjs)，加载项目配置时即拒绝两类服务，无需监听端口。此项降低暴露面，不能消除依赖匹配，也不能保护绕过项目配置另开的服务。
- 后续需整体升级 DCloud 编译链，核对插件兼容范围、干净安装、微信构建、开发者工具操作和同口径复扫。当前保留两项风险，未作安全放行。此次仅复查依赖和改动涉及的访问范围，没有执行外部扫描、生产环境测试或完整渗透测试。

## 前次基线和实施顺序

依次检查打包 JAR、Web 和微信锁文件。优先验证同维护分支的兼容补丁。以实际解析、测试、构建和离线复扫为准。不能从扫描匹配推断已可利用，不能将开发依赖当成已进入小程序运行包。

依据为[双端业务审查](../../product/business-completeness-v92.md)、配套 Excel、[安全审查](../security-review-20261226.md)和[原始依赖清单](../security-dependencies-20261226.csv)。起点为 v2 的 53673b6。按照角色、当前场、对象状态与版本校验，拒绝场景不得新增业务结果。

## 原报告的 134 组匹配

原复扫 53 组不再匹配。以下为剩余 81 组的组件分布，原始编号与修复范围见上方 CSV。

| 组件 | 版本 | 严重 | 高 | 中 | 低 |
|---|---|---|---|---|---|
| io.micrometer:micrometer-core | 1.15.11 | 0 | 2 | 0 | 0 |
| io.netty:netty-codec | 4.1.133.Final | 0 | 1 | 0 | 0 |
| io.netty:netty-handler | 4.1.133.Final | 1 | 3 | 1 | 0 |
| io.projectreactor:reactor-core | 3.7.18 | 0 | 0 | 2 | 0 |
| npm:@intlify/core-base | 9.1.9 | 0 | 1 | 1 | 1 |
| npm:@intlify/message-resolver | 9.1.9 | 0 | 1 | 0 | 0 |
| npm:@vue/server-renderer | 3.4.21 | 0 | 1 | 0 | 0 |
| npm:adm-zip | 0.5.18 | 0 | 5 | 3 | 0 |
| npm:esbuild | 0.20.2 / 0.21.5 | 0 | 0 | 1 | 0 |
| npm:jpeg-js | 0.3.7 | 0 | 1 | 1 | 0 |
| npm:minimatch | 9.0.9 | 0 | 0 | 2 | 0 |
| npm:phin | 2.9.3 | 0 | 0 | 1 | 0 |
| npm:vite | 5.4.21 | 1 | 1 | 6 | 1 |
| ognl:ognl | 3.4.4 | 0 | 0 | 1 | 0 |
| org.apache.tomcat.embed:tomcat-embed-core | 10.1.54 | 9 | 4 | 1 | 1 |
| org.springframework.ai:spring-ai-model | 1.1.4 | 0 | 1 | 0 | 0 |
| org.springframework.boot:spring-boot-autoconfigure | 3.5.14 | 1 | 0 | 1 | 0 |
| org.springframework.boot:spring-boot-starter-mail | 3.5.14 | 0 | 0 | 1 | 0 |
| org.springframework.data:spring-data-commons | 3.5.11 | 0 | 2 | 2 | 0 |
| org.springframework.data:spring-data-keyvalue | 3.5.11 | 0 | 0 | 1 | 0 |
| org.springframework:spring-beans | 6.2.18 | 0 | 1 | 0 | 0 |
| org.springframework:spring-core | 6.2.18 | 0 | 0 | 0 | 1 |
| org.springframework:spring-expression | 6.2.18 | 0 | 1 | 1 | 1 |
| org.springframework:spring-web | 6.2.18 | 0 | 1 | 2 | 0 |
| org.springframework:spring-webmvc | 6.2.18 | 3 | 2 | 5 | 0 |

## 验证与回退

按涉及范围执行后端隔离回归、Web 单测和构建、小程序单测和构建。未运行的项目单列。仅在一次性测试环境执行迁移，原库、绑定和生产配置保持不变。回退以批次提交为界，保留已写历史，迁移问题用前向补丁修正。

## 本次执行结果

后端使用 Spring Boot 3.5.16、Spring Framework 6.2.19、Tomcat 10.1.63、Netty 4.1.142.Final、Micrometer 1.15.12 和 Spring AI 1.1.6。小程序锁定两项 @intlify 依赖到 9.1.11，更新 adm-zip 与 jpeg-js。未改 Web 依赖。

在隔离目录对实际打包的 BOOT-INF/lib、Web 与小程序两份锁文件（含开发依赖）使用相同的离线 Trivy 库复扫。不发送代码或清单。后端匹配由 52 条降至 10 条，Web 为 0，小程序仍有 17 条。三个目标合计 27 条，按实际安装位置和版本计算，esbuild 两个版本各计一次。此口径与原 CSV 跨版本合并的 134 组记录有区别。

| 范围 | 组件 | 版本 | 严重性 | 匹配公告 |
|---|---|---|---|---|
| 服务端 | io.projectreactor:reactor-core | 3.7.19 | MEDIUM | CVE-2026-47857 |
| 服务端 | io.projectreactor:reactor-core | 3.7.19 | MEDIUM | CVE-2026-47863 |
| 服务端 | ognl:ognl | 3.4.4 | MEDIUM | CVE-2026-113730 |
| 服务端 | org.springframework.boot:spring-boot-autoconfigure | 3.5.16 | CRITICAL | CVE-2026-59414 |
| 服务端 | org.springframework:spring-beans | 6.2.19 | HIGH | CVE-2026-59282 |
| 服务端 | org.springframework:spring-web | 6.2.19 | HIGH | CVE-2026-47889 |
| 服务端 | org.springframework:spring-web | 6.2.19 | MEDIUM | CVE-2026-59281 |
| 服务端 | org.springframework:spring-webmvc | 6.2.19 | CRITICAL | CVE-2026-47884 |
| 服务端 | org.springframework:spring-webmvc | 6.2.19 | CRITICAL | CVE-2026-47890 |
| 服务端 | org.springframework:spring-webmvc | 6.2.19 | CRITICAL | CVE-2026-59313 |
| 小程序 | @intlify/core-base | 9.1.11 | MEDIUM | CVE-2025-53892 |
| 小程序 | @intlify/core-base | 9.1.11 | LOW | CVE-2026-118256 |
| 小程序 | @vue/server-renderer | 3.4.21 | HIGH | GHSA-g2v6-rqmx-r4w6 |
| 小程序 | esbuild | 0.20.2 | MEDIUM | GHSA-67mh-4wv8-2f99 |
| 小程序 | esbuild | 0.21.5 | MEDIUM | GHSA-67mh-4wv8-2f99 |
| 小程序 | minimatch | 9.0.9 | MEDIUM | CVE-2026-118764 |
| 小程序 | minimatch | 9.0.9 | MEDIUM | CVE-2026-140006 |
| 小程序 | phin | 2.9.3 | MEDIUM | GHSA-x565-32qp-m3vf |
| 小程序 | vite | 5.4.21 | CRITICAL | CVE-2026-140097 |
| 小程序 | vite | 5.4.21 | HIGH | CVE-2026-112942 |
| 小程序 | vite | 5.4.21 | MEDIUM | CVE-2026-112943 |
| 小程序 | vite | 5.4.21 | MEDIUM | CVE-2026-112944 |
| 小程序 | vite | 5.4.21 | MEDIUM | CVE-2026-112946 |
| 小程序 | vite | 5.4.21 | MEDIUM | CVE-2026-39365 |
| 小程序 | vite | 5.4.21 | MEDIUM | CVE-2026-53571 |
| 小程序 | vite | 5.4.21 | MEDIUM | CVE-2026-53632 |
| 小程序 | vite | 5.4.21 | LOW | CVE-2026-112945 |

### 上轮待处理项（更新见文首）

- 5 条严重、4 条高危匹配仍需跟踪，不能据此签发生产安全放行。优先在独立升级分支验证 Spring 7 与对应 Boot 版本，回归会话、MVC、SSE、序列化和全部集成测试。离线库未给出 Boot 自动配置这条记录的修复版本。Reactor 应按整套 BOM 验证。OGNL 位于 MyBatis 3.5.19 包内，单独覆盖外部版本不会更换内嵌实现。
- 小程序需连同 uni-app、Vue 和 Vite 验证升级，检查微信产物、外部依赖和开发服务。保留现行构建链时不对外开放开发服务。匹配开发依赖不代表同一代码进入正式微信包。
- 本轮未复跑 Gitleaks、Semgrep 或对生产服务做检测，原始报告保留。离线匹配也不判定实际可利用性。
