# V96 微信编译链兼容升级

2026-12-26，基线为 `6f6c2c0`。仅调整[小程序 npm 配置](../../miniapp/package.json)、[锁文件](../../miniapp/package-lock.json)及[构建回归](../../miniapp/tests/vite-config.test.mjs)。没有更换微信运行框架、页面、业务接口或登录配置。

## 版本选择

[上轮离线复扫](execution-v92/02-dependencies.md)中 Vite 5.4.21 仍匹配 CVE-2026-140097 和 CVE-2026-112942。选择两者在 6.x 分支的共同修复版本 6.4.6。

| 包 | 之前 | 现在 |
| --- | --- | --- |
| vite | 5.4.21 | 6.4.6 |
| @vitejs/plugin-vue | 5.1.0 | 5.2.4 |
| @vitejs/plugin-vue-jsx | 3.1.0 | 4.2.0 |
| @vitejs/plugin-legacy | 5.3.2 | 6.1.2 |

三个 DCloud 包保持 `3.0.0-4060620250520001`。当前 [DCloud 插件的原始声明](https://registry.npmjs.org/@dcloudio%2Fvite-plugin-uni/3.0.0-4060620250520001)限定 `vite ^5.2.8`，并指定了三个旧版配套插件。检查 npm 官方元数据后，未找到同时满足修复版本和当前稳定编译链要求的 DCloud 发行组合。

使用 [npm 嵌套 overrides](https://docs.npmjs.com/cli/v11/configuring-npm/package-json/#overrides) 仅在该插件下指定兼容 Vite 6 的配套版本，Vite 用 `$vite` 指向项目直接依赖。锁文件保留上游真实声明和完整性校验。没有设置 `--force`、`--legacy-peer-deps` 或扫描排除项。依赖树通过核验依赖于这些项目级覆盖。DCloud 尚未对这个组合声明支持，后续官方支持适配版本时应一并移除覆盖，重新编译和验收。

## 实测

本机 Windows、Node.js 24.16.0、npm 11.13.0。以下命令从仓库根目录执行。离线安装使用已准备的 npm 缓存。

```powershell
npm --prefix miniapp ci --offline --strict-peer-deps --no-audit --no-fund
npm --prefix miniapp ls --all
npm --prefix miniapp ls vite --all
npm --prefix miniapp test
npm --prefix miniapp run build
npm --prefix miniapp run dev:mp-weixin
```

- 干净安装和依赖树检查均退出 0，未见 `invalid`。DCloud 插件及三个配套插件实际解析到同一份 6.4.6。锁文件全部已解析包均有 npm 官方源地址和完整性摘要。安装仍有 phin 与 @intlify/message-resolver 的上游弃用提示。
- 旧依赖下新增的版本检查失败，升级后 156 项小程序测试全部通过。两项 HTTP 开发和预览拒绝用例仍通过，[项目配置](../../miniapp/vite.config.ts)继续只允许构建。版本检查用于防止回退和重复安装，后续版本仍须独立复扫。
- 在两份隔离目录使用相同小程序源码和相同无效测试域名，分别按两份锁文件安装和生产编译。两次 `vue-tsc` 与编译均通过。输出均含 9 个页面、67 个文件，总计 551924 字节。按相对路径逐个计算 SHA-256，67 份完全一致。升级包全部 JavaScript 通过语法检查。
- 微信监听编译完成首轮输出。在临时副本改动一处页面文字，确认对应产物变化，恢复后再次确认产物恢复。两次增量编译通过后主动结束监听。未在真实页面保留测试文本。

2026-12-27 补充验证。完成异常详情按需加载后，小程序 159 项测试和生产构建通过。在微信开发者工具使用独立演示库复验真实微信登录、临时绑定、巡检直达异常、返回与解绑，详见[请求计数和范围](v96-performance.md)。两次产物完全一致的结论仅针对前述相同业务代码下的依赖对照。

## 离线复扫、边界与回退

同一份本地 Trivy 漏洞库按相同条件扫描小程序锁文件，包含开发依赖。两条原 Vite 严重及高危匹配均已消失，没有排除编译器或插件。

| 小程序锁文件 | 解析包数 | 严重 | 高危 | 中危 | 低危 | 合计 |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| 升级前 | 581 | 1 | 1 | 12 | 2 | 16 |
| 升级后 | 587 | 0 | 0 | 5 | 1 | 6 |

以上兼容结论限于本机 Node.js、npm 和微信编译目标。其他 uni-app 目标、其他操作系统和实体手机未在这组测试中验证。扫描没有覆盖未来公告，仍有 6 条较低等级的依赖匹配需要跟踪。

如果受控版本组合导致微信构建或运行回归，先停止发布，保留复现输入。在隔离工作副本中同时回退本批的 npm 配置、锁文件及对应版本测试，再执行干净安装、单测、编译和开发者工具复验。切勿只移除某个插件覆盖或在原 node_modules 上混装。回退至 `6f6c2c0` 的依赖会重新引入两条严重与高危匹配，必须保留 HTTP 服务禁令，仅用于本地对照，重新消除风险后再评估发布。无需变更数据库或微信绑定。
