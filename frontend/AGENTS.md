# Web 开发

## 组件使用

- **统一使用 Element Plus，禁止自定义基础 UI 组件。** 按钮、表单、输入框、选择器、表格、分页、菜单、弹窗、抽屉和消息提示等均使用官方组件或服务。禁止用原生标签、Tailwind CSS 或其他组件库重做这些控件。
- 业务页面可组合官方组件，通过公开的属性、事件、插槽和主题变量满足需求。页面布局、间距和响应式适配可使用 Tailwind CSS。不要覆盖组件内部结构或重写默认交互。
- 开发前先核对当前安装版本支持的组件和用法。若官方组件组合仍无法满足需求，先说明缺口，待用户确认后再采用自定义方案。

## 列表与操作设计

- 新增和修改高频列表优先遵循 [Web 设计系统](../docs/design/design-system.md)，复用 [列表变量及布局](src/styles/list-design.css) 的 mz-list-page、mz-page-heading、mz-list-surface、mz-list-toolbar、mz-action-group、mz-form-actions；不为每页重复定义字号、卡片描边与按钮间距。
- 正文 14/21、标签 14/20、分组标题 16/22、列表主标题 18/24、页面标题 20/28；常规 400/500 字重，绿色主操作、8px 控件圆角，列表白底直角、一条轻分隔线。一个操作组仅保留一个实色主按钮，低频行操作收进现有 Element Plus 下拉或详情。
- 桌面 1366px、窄屏 390px 实测；窄屏边距 16px、常用点击控件至少 44px；横向滚动只能发生在导航/必要宽表内部，不能带动整页。检查键盘焦点、空态、错误态、真实数据访问及 4.5:1 正文/3:1 必要控件边界对比。

## 滚动条

- Web 全局统一纵向/横向滚动条：轨道背景透明、无首尾箭头、停止滚动 200ms 后隐藏游标，活动和拖动时显示；不通过动态改变宽度、display 或 overflow 引发布局跳动。统一在 [scrollbars.css](src/styles/scrollbars.css) 与 [scrollbar-activity.ts](src/shared/utils/scrollbar-activity.ts) 实现，禁止各业务页重复配置。原生滚动及 Element Plus 自定义滚动条、动态挂载和 Portal/弹层均通过事件代理生效；保留鼠标、键盘、触屏滚动及拖动，高对比模式尊重系统可访问性。
- 修改统一滚动行为时运行 `node --experimental-strip-types --test frontend/tests/scrollbar.test.mjs`，并真实浏览器检查原生、横向/纵向、嵌套、Element Plus 与 PDF 预览滚动，验证空闲超时和不产生整页溢出。浏览器/OS 原生控件与嵌入异源内容的系统级滚动条不由应用控制。

## 工程与验证

- 按[项目配图与图标约定](../AGENTS.md)主动生成页面素材。结合桌面和窄屏预览检查主体裁切、文字对比度与按钮可读性。为图片预留布局尺寸，按展示尺寸优化文件，非首屏素材按需加载。启用减少动态效果时使用静态图替代 GIF。
- 新业务 SVG 放入 `public/icons/`，同步更新 [图标映射](src/prototype/icons.ts) 和 [图鉴](../docs/design/icons.md)。配图与图标不替代 Element Plus 基础控件。

- 使用 Vue 3、TypeScript 严格模式、Vue Router、Pinia、Element Plus 和 Tailwind CSS。入口见 [main.ts](src/main.ts)，主题见 [style.css](src/styles/index.css)。沿用单一 Web 工程，按业务组织页面，共享状态才进入 Pinia。
- 修改 UI 前检查 [依赖](package.json)、已有组件与样式，遵循根目录图标规则。已安装 `@hugeicons/vue` 和 `@hugeicons/core-free-icons`，优先按需导入。不要引入旧版后台的图标包。
- 业务请求使用相对路径 `/api`，本地代理见 [Vite 配置](vite.config.ts)。区分请求中、空数据、权限不足与网络失败。避免重复提交。菜单可见性与接口授权分别验证。
- 从仓库根目录运行 `npm --prefix frontend ci` 安装锁定依赖，运行 `npm --prefix frontend run build` 检查类型并打包。页面改动用 `npm --prefix frontend run dev` 查看实际效果，检查窄屏、桌面、键盘焦点和错误状态。记录无法实际验证的场景。

## 登录状态

- Web 使用服务端签发的 HttpOnly、SameSite=Strict、host-only 持久化 Cookie（API 路径、固定 8 小时；非回环必须 HTTPS/Secure）。禁止在 sessionStorage/localStorage/JS 可读字段保存登录令牌或密码；旧 tab 凭据仅清除，升级后允许首次重新登录。所有 Web 请求通过统一 store，加 X-PigHealth-Web、已核验的非秘密会话 ID 与上下文版本；写操作验证同源 Origin，SSE 同样核权。新标签、刷新、恢复前台和跨标签变更均重新 GET /me；在重验期间隐藏业务、禁止使用旧会话/范围提交写请求或自动重放，迟到响应不可覆盖新会话。退出须确认服务端撤销并清除 Cookie，再通知其他标签；网络故障可重试，不假报已退出。
- 身份/会话改动执行 `npm --prefix frontend run test:session`、前端构建及后端真实会话测试；真实浏览器验证无 opener 新标签、整浏览器关闭后重开、跨标签换场/退出、网络重试及撤销/过期。生产安全边界参考 [会话契约](../docs/api/workspace.md)。

## 信息录入与富文本

- 长篇信息（文章正文、疾病兽药概述与注意事项、知识资料正文、病例待核实项/会诊意见）统一复用 RichTextEditor 与 RichTextView，按 [信息录入控件选型](../docs/design/rich-text.md) 判断新增字段。禁止所有字段一律套 textarea 或富文本；数量、密码、处方指令、审计原因、引用原文等用语义合适的原有控件。
- 富文本仅存受限 Markdown 文本，关闭原始 HTML、外链和远程图片。禁止直接把 API 文本传给 v-html；使用共享安全渲染组件。保留服务端权限、审计、原长度及只读跨端兼容；新编辑器按需加载。

## 源码目录与依赖边界

```text
src/
├── main.ts             # 应用启动与全局插件，不放业务
├── router/             # 路由注册与懒加载入口
├── layouts/            # 工作区框架、组合与跨模块操作弹窗
├── pages/              # 独立诊断/图标页面
├── features/           # 业务域（一个领域一个目录）
│   ├── auth/           # 登录
│   ├── profile/        # 个人中心
│   ├── farm/           # 猪场存栏和个体档案
│   ├── health/         # 巡检、异常、接诊
│   ├── clinical/       # 病例会诊和处置
│   ├── medicine/       # 处方、兽药库存、防疫
│   ├── knowledge/      # 知识库、文章、目录和审核
│   ├── ai/             # AI 助手与模型
│   ├── dashboard/      # 工作台
│   ├── reporting/      # 趋势和授权导出
│   └── notifications/  # 消息、审计、提醒
├── stores/             # Pinia 全局会话；统一请求/身份失效处理
├── api/                # API 错误类型与错误码映射
├── types/              # 跨领域接口类型（会话及角色上下文等）
├── shared/             # 公共组件、工具函数、常量和跨域模型
├── styles/             # 全局主题和列表设计变量
└── prototype/          # 独立原型和模拟数据，禁止生产业务模块依赖
```

- 同领域私有子组件放 `features/<domain>/components/`；页面内部类型优先就近维护。只在真实跨域复用时移动至 `shared/` 或 `types/`，不创建空目录与机械分层。领域代码禁止反向导入工作区布局；布局负责页面组合，不承担领域专有表单。
- Vue 组件跨目录导入用 `@/`（`src/` 别名），同目录用相对引用；仓库根 `shared/` 继续供小程序与 Web 共同使用，不复制逻辑。API 访问沿用 `useSession().api` 与事件流方法，统一上下文头、版本、幂等键和 401 会话失效。不要另建绕过权限校验的 fetch 客户端。
- 修改目录后执行 `npm --prefix frontend run test:architecture`、`test:session`、`test:rich-text` 与 `build`；保持现有路由 URL、懒加载、CSS 导入顺序与权限/业务语义不变。

## 弹窗与抽屉

- 所有业务与演示页面的模态弹窗、抽屉、编程式确认/输入框必须使用共享 `MzDialog`、`MzDrawer`、`MzMessageBox`（`src/shared/components/overlay/`），由 Element Plus 官方 header slot、fullscreen、size 控制当前视口内全屏与还原；禁止直接新增 ElDialog、ElDrawer、ElMessageBox 或另造基础交互。非模态 Tooltip、Popover、Dropdown、Toast 不适用。
- 全屏按钮紧邻关闭按钮，保留各业务原有宽度、方向、关闭限制、焦点陷阱、键盘及底部操作；窗口下次打开恢复初始尺寸，嵌套弹窗状态独立。全屏不是浏览器 F11，不应丢失表单内容或 PDF 页码/缩放。验收需包含桌面/390px、嵌套窗口、确认/取消/输入校验以及纵横滚动行为。

- 回归命令：`node --experimental-strip-types --test frontend/tests/overlay.test.mjs`、`npm --prefix frontend run test:architecture`。Vite 开发服务运行时，已有 Python Playwright/Chrome 的环境可执行 `python frontend/tests/overlay-browser.py`；可选环境变量 PIGHEALTH_QA_ADMIN_PASSWORD 仅用于本地演示账号的真实知识库 PDF 验收，不在仓库保存凭据。
