# 牧知 · PigHealthSmartMedicine V2

生猪健康管理智慧医药系统。当前分支为独立工程基线，旧版保留在 `master`。

接续开发请先读 [Codex 开发指南](AGENTS.md)，再查看 [当前进度与交接](docs/engineering/STATUS.md) 和 [架构决策](docs/engineering/decisions/README.md)。

## 本地启动

使用 JDK 25、Maven 3.9、Node.js 24、npm 和 Docker Compose V2。在仓库根目录打开 PowerShell，确认 `JAVA_HOME` 指向 JDK 25。

```powershell
./scripts/dev.ps1
```

脚本首次运行会在 `deploy/.env` 生成随机的本地数据库与对象存储密码，启动依赖、构建后端并在前台运行。该文件不纳入 Git，保留数据卷时请保留密码。访问 [健康检查](http://127.0.0.1:18080/api/health) 可查看 HTTP 服务状态。

另开一个终端运行 Web 开发服务器。开发代理会把 `/api` 转发至本机 18080 端口。

```powershell
npm --prefix frontend ci
npm --prefix frontend run dev
```

微信小程序使用独立的 uni-app 工程。构建后将 `miniapp/dist/build/mp-weixin` 导入微信开发者工具。正式发布前需配置自己的微信 AppID。

```powershell
npm --prefix miniapp ci
npm --prefix miniapp run build
```

按 Ctrl+C 停止应用。执行 `docker-compose -f deploy/compose.yaml down` 停止依赖并保留数据卷。仅安装 Compose 插件时将命令中的 `docker-compose` 换成 `docker compose`。

## 工程边界

| 目录 | 用途 |
| --- | --- |
| backend | Spring Boot 3.5 模块化单体。boot 负责启动，common、system、farm、health、clinical、medicine、knowledge、ai 分别承载公共能力、权限、猪场、巡检、诊疗、医药、知识库和 AI |
| frontend | Vue 3、TypeScript、Pinia、Vue Router、Element Plus、Tailwind CSS、Hugeicons，当前仅提供连接检测页 |
| miniapp | uni-app 微信小程序启动页 |
| deploy | 本机 PostgreSQL 17 + pgvector (15432)、Redis (16379)、MinIO (19000 / 19001) |

[JDocIndex](https://github.com/linyshdhhcb/JDocIndex) 0.1.1 以 Spring Boot Starter 内嵌运行。DocumentProcessingService 将文档处理交给单线程有界队列，生成复核材料。每个本地索引目录只允许一个写入实例。Starter 的 LocalIndex 使用内存中的活动索引，Flyway 目前仅启用 vector 扩展。审核发布、pgvector 写入、在线问答、认证授权和业务页面尚待实现。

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
