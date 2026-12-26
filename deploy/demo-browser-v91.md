# 四角色晚班交接样本

这是 2026-12-26 的虚构本地演示快照。时间固定，日后启动定时任务可能产生逾期提醒。仅在全新、专用、无其他用户和服务写入的 V91 本地库使用。不要连接正常开发库或生产环境。与自动故事脚本二选一。

先创建名为 `muzhi_qa_demo_evening` 的独立库，用项目后端的 DB_URL 指向该库执行 Flyway 至 V91，停止该实例。以下 PowerShell 7 命令在仓库根目录运行，要求项目本地 Docker 容器已启动。

```powershell
$OutputEncoding = [Text.UTF8Encoding]::new($false)
foreach ($file in 'deploy/demo-seed.sql','deploy/demo-browser-v91.sql') {
    Get-Content -Raw -Encoding utf8 $file |
        docker exec -i pighealth-v2-postgres-1 psql -U pighealth -d muzhi_qa_demo_evening -v ON_ERROR_STOP=1 -v MUZHI_LOCAL_DEMO=local-only
    if ($LASTEXITCODE) { throw "导入失败 $file" }
}
```

重新启动指向该库的本地实例。账号说明见 [README](../README.md)。第二个文件含 21 张表的 45 行业务样本，不含账号、密码、会话、微信绑定、命令回执或原始审计日志。导入事务内临时停用病例待办和消息派生的三个触发器，恢复已有记录后重新开启，约束与审计捕获保持启用。重复导入将报错。

| 浏览器角色 | 访问菜单数 | 可复查的操作结果 |
| --- | ---: | --- |
| 平台管理员 | 10 | 发布《晚班交接如何复核存栏差异》 |
| 场长 | 25 | 新建二栏和 QY-2612-A，入栏 48 头，转栏 6 头，核对 42 和 6，派发巡检和分派兽医 |
| 养殖员 | 16 | 领取巡检，逐项填写，联合上报两头异常，开始 PH-1 任务并提交部分反馈 |
| 兽医 | 20 | 接诊建案，登记事实、待核实项和专业确认，拟定并签发第一版观察方案 |

菜单计数包含各角色共有页面，仅代表打开过。保留执行中任务供接手体验。未覆盖全部写入分支，例如复查结案、会诊、处方库存、防疫、权限交接、知识审核、模型接入和互斥的退回或撤销路径。
