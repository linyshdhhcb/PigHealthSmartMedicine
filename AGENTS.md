# 牧知 V2 · Codex 开发指南

本仓库是 PigHealthSmartMedicine V2。默认用简体中文沟通，代码标识符使用英文。项目从 `v2` 空根提交起步，`master` 保留旧版。不要自动合并旧版代码或切换分支。

## 开始任务

1. 执行 `git status -sb`、`git log -5 --oneline`，检查当前分支和已有改动。保留用户工作，避免覆盖、清理或暂存无关文件。
2. 接续开发时先读 [开发交接](docs/engineering/STATUS.md)，按需查 [架构决策](docs/engineering/decisions/README.md) 和 [本地运行说明](README.md)。核对源码、配置与测试。交接记录可能落后于当前分支。
3. 根据改动路径阅读下表的局部规则。跨目录任务分别检查涉及的范围。当前用户明确要求优先于项目默认约定。
4. 把本次目标整理为可验证的行为。小改动直接执行。涉及数据模型、接口或多端协作时，先明确影响范围、失败行为和验收方法。区分用户已确认的决定与开发建议。

| 改动范围 | 局部指南 | 最低相关验证 |
| --- | --- | --- |
| Java、Flyway、JDocIndex | [backend](backend/AGENTS.md) | `mvn -f backend/pom.xml clean verify` |
| Web | [frontend](frontend/AGENTS.md) | `npm --prefix frontend run build` |
| 微信小程序 | [miniapp](miniapp/AGENTS.md) | `npm --prefix miniapp run build` |
| 容器、环境变量与启动脚本 | [deploy](deploy/AGENTS.md) | 检查 Compose 配置与受影响的启动流程 |
| 仅文档 | 检查相对链接、路径和命令 | `git diff --check`，暂存后再用 `git diff --cached --check` |

## 开发边界

- 在现有模块内实现最小完整功能。优先沿用仓库工具和依赖，变更技术栈时说明原因。Web 和小程序各用自己的 npm 锁文件。
- 跨端接口同步核对方法、路径、参数、响应、权限与错误处理。业务权限在服务端校验，猪场数据范围来自已验证的成员关系。测试包含未授权和跨场访问。
- 涉及 AI 的结果要保留证据来源，区分建议与兽医确认。未审核文档、无权限数据不能进入回答上下文。使用虚构测试数据。
- 不提交或回显密钥、令牌、真实业务数据、`deploy/.env`、本地索引和构建产物。不要为了测试重置用户数据库或删除数据卷。

## Web 组件约定

Web 前端统一使用 **Element Plus**，禁止自定义基础 UI 组件或引入其他 UI 组件库。业务页面通过组合 Element Plus 组件实现，具体要求见 [Web 开发指南](frontend/AGENTS.md)。此约定仅适用于 Web 端。

## UI 图标约定

修改 UI 前检查目标端已安装的图标库、组件和样式，沿用现有图标家族。新工程尚无图标库时优先使用免费 Hugeicons Stroke Rounded。标准概念使用成熟图标集。没有合适业务图标时使用 icon-design 技能制作可编辑 SVG，匹配尺寸、线宽、圆角、视觉留白和重量。颜色沿用主题，支持时使用 `currentColor`。使用稳定的文件名或组件名，按项目惯例接入。在浅色和深色背景按实际尺寸预览，检查与按钮、文字的对齐。

## 提交与交接

- 按独立功能分批本地提交，使用中文 Conventional Commits，如 `feat(system): 增加当前用户查询`。每批保持可理解、可验证。不要使用全量暂存夹带其他工作。用户明确要求暂不提交时遵从该要求。
- 每批检查 `git diff --cached --stat` 和实际差异，完成后检查工作区。未经明确要求不推送、不改写已发布历史。
- 改变运行方式时更新 README，改变长期架构时补充决策记录。阶段完成或中断时按交接页说明更新状态。避免把临时进度写到本文件。
- 最终说明完成范围、实际验证、未验证项和提交情况。跳过、失败与通过分别报告。
