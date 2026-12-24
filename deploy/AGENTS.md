# 本地依赖与环境

- [Compose](compose.yaml) 提供 PostgreSQL、Redis、MinIO。仅绑定回环地址。修改端口、凭据名或卷时同步核对 [启动脚本](../scripts/dev.ps1)、[后端配置](../backend/pighealth-boot/src/main/resources/application.yml)、[Web 代理](../frontend/vite.config.ts) 和 README。
- 本地密码由启动脚本首次生成。复用已有 `deploy/.env`，保留密码与卷的对应关系。只记录变量名，不将解析后的 Compose 配置或密码输出到日志。
- 从根目录执行 `docker-compose -f deploy/compose.yaml config --quiet`。仅安装 Compose 插件时用 `docker compose`。检查启动前已有的服务，验证完成后仅停止本次自行启动且不再需要的服务，保留数据卷。
- 改动启动脚本时使用 PowerShell 语法检查和本地启动验证。数据库测试只连接明确的开发库。避免通过清空数据库、删除卷或覆盖环境配置来修复启动问题。
