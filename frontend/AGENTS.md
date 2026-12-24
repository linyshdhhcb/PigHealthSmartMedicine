# Web 开发

- 使用 Vue 3、TypeScript 严格模式、Vue Router、Pinia、Element Plus 和 Tailwind CSS。入口见 [main.ts](src/main.ts)，主题见 [style.css](src/style.css)。沿用单一 Web 工程，按业务组织页面，共享状态才进入 Pinia。
- 修改 UI 前检查 [依赖](package.json)、已有组件与样式，遵循根目录图标规则。已安装 `@hugeicons/vue` 和 `@hugeicons/core-free-icons`，优先按需导入。不要引入旧版后台的图标包。
- 业务请求使用相对路径 `/api`，本地代理见 [Vite 配置](vite.config.ts)。区分请求中、空数据、权限不足与网络失败。避免重复提交。菜单可见性与接口授权分别验证。
- 从仓库根目录运行 `npm --prefix frontend ci` 安装锁定依赖，运行 `npm --prefix frontend run build` 检查类型并打包。页面改动用 `npm --prefix frontend run dev` 查看实际效果，检查窄屏、桌面、键盘焦点和错误状态。记录无法实际验证的场景。
