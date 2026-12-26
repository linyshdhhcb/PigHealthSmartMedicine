# V96 Web 页面加载专项

2026-12-26 使用 Chrome 159.0.8154.59 对比两个生产构建。基线为 `6f6c2c0`，优化版仅换 Web 产物。两次均经 Vite preview 在同一回环端口 35799 提供页面，访问 38099 的同一基线后端和独立演示库 `muzhi_qa_demo_perfpages`。后端压测中的改动未计入本表。

## 实测结果

每版先预热一轮，再取 5 个独立浏览器上下文的中位数。表中时间为每段的独立耗时，不能直接相加。

| 指标 | 基线 | 优化后 | 变化 |
| --- | ---: | ---: | --- |
| 登录页 JavaScript 解码后体积 | 771,541 B | 336,322 B | 减少 56.4% |
| 登录页全部子资源编码后正文 | 488,415 B | 349,126 B | 减少 28.5% |
| 登录页子资源数 | 12 | 12 | 持平 |
| 导航开始到登录框可见 | 608 ms | 495 ms | 缩短 18.6% |
| 点击登录到个人空间选择器可见 | 424 ms | 422 ms | 差异 2 ms |
| 选择演示猪场到工作台指标出现 | 569 ms | 574 ms | 增加 5 ms |
| 点击健康巡检到首行出现 | 276 ms | 242 ms | 缩短 12.3% |
| 点击异常上报到首行出现 | 243 ms | 197 ms | 缩短 18.9% |
| 浏览巡检及异常两页的业务请求 | 6 | 2 | 减少 4 次 |

- 视口 1366 × 810。Chrome 网络模拟设置为 40 ms 延迟，上下行各 1,250,000 B/s。每轮冷缓存、相同顺序，场长登录后切至 DEMO_LOCAL，依次进入两张列表再退出。浏览器按动画帧检查目标元素的布局框。登录资源统计取登录页网络空闲后的 Resource Timing，包含初始会话探测，不含 HTML、报文头和登录后的资源。列表请求从工作台网络空闲后起算，保留两页的接口名以识别后台轮询。
- 体积和请求数在 5 次采样中一致。工作台实测增加 5 ms，样本范围重叠，不能认定该页提速。单浏览器结果受本机调度和回环代理影响，未测移动设备、生产 CDN、真实广域网或多人同时访问页面。接口并发测试和数据库锁等待需单独评估。

## 实施与核验

1. [会话入口](../../frontend/src/layouts/SessionEntry.vue)先处理登录、身份恢复和错误提示。输入账号前无需下载整套工作区。点击登录时预取静态模块，只有完成身份与空间验证后才挂载业务内容。复用原有加载失败重试。保留退出、切换空间和恢复时隐藏旧数据的边界。
2. [巡检和异常列表](../../frontend/src/features/health/FieldPanel.vue)只请求列表本身。打开上报时按当前场读取存栏，分派时只取必要的人员，计划编辑同时取两类资料。[选项加载逻辑](../../frontend/src/features/health/field-options.ts)通过栏位、场舍两级索引组装可选位置，每次打开重新核验，未引入跨会话或跨场缓存。旧页面卸载或详情已关闭时不再打开操作窗口。
3. Web 类型检查及生产构建通过，99 个 Node 测试通过，包括[选项权限与刷新测试](../../frontend/tests/field-options.test.mjs)。[四角色生产页面检查](../../frontend/tests/demo-browser.py)通过管理员 10 页、场长 25 页、兽医 20 页和养殖员 16 页，检查了 390 和 1366 两个宽度。
4. 优化版在 Chrome 中打开场长临时上报，核对只请求目录并选择批次。新建巡检计划，核对目录与候选人各取一次，选择二栏和养殖员后取消。养殖员没有分派、值班和接诊入口，打开临时上报也不请求候选人。分别在匿名和已登录状态下拦截一次本地身份请求模拟断网，重试前不显示登录或业务内容，恢复后可继续，退出后回到登录。测试没有提交新计划或上报。

## 复跑

使用本机 Python、Playwright 和 Chrome。按照[演示数据说明](../../deploy/demo-browser-v92.md)准备新建的 V96 隔离库与配套后端。先确认其实际数据库、允许的 Web 来源和回环端口，脚本只能检查库名格式和访问来源。以下端口仅用于说明本轮执行环境。登录口令通过进程环境变量 `PIGHEALTH_QA_PASSWORD` 提供，不写入日志及脚本。

在每版代码分别以相同 npm 锁文件构建，保留两份产物，依次在同一端口启动预览。第一终端从仓库根目录运行下列命令。

```powershell
$env:PIGHEALTH_DEV_API_PORT = '38099'
npm --prefix frontend run build
Set-Location frontend
node node_modules/vite/bin/vite.js preview --host 127.0.0.1 --port 35799 --strictPort
```

第二终端运行[测量脚本](../../frontend/tests/web-performance-browser.py)，对基线使用同一份脚本。正常模式打印预热、逐轮结果和中位数，`--check` 仅对优化版检查表单和网络恢复。

```powershell
$env:PIGHEALTH_WEB_PREVIEW_PORT = '35799'
$env:PIGHEALTH_QA_WRITE = 'muzhi_qa_demo_perfpages'
python -B frontend/tests/web-performance-browser.py
python -B frontend/tests/web-performance-browser.py --check
```
