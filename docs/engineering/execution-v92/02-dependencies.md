# 第 02 批 · 依赖风险处置

## 范围与实施顺序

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
