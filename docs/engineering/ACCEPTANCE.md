# 首版业务验收记录

对照 [PRD 第六节](../product/PRD.md) 与 [角色矩阵](../product/user-roles.md)。仅使用虚构数据。以下场景记录已验证的边界及尚需验证的部分，不以编译成功代替业务验收。

| 场景 | 已核实的证据 | 尚需覆盖 |
|---|---|---|
| 1 弱网与接诊 | [ConcurrentClaimIT](../../backend/pighealth-boot/src/test/java/com/linyi/pighealth/ConcurrentClaimIT.java) 用同一客户端事件重放两次，验证只有一个异常。两名有资格的值班兽医先分别读取，再用不同会话、相同版本并发接诊。成功响应、接诊事件、成功审计各一条，事件责任人与胜方匹配 | 微信真机断网、进程退出及恢复 |
| 2 跨场隔离 | [CrossFarmIT](../../backend/pighealth-boot/src/test/java/com/linyi/pighealth/CrossFarmIT.java) 上传并绑定 PNG，逐字节比对甲场兽医回读。切至平台及乙场后拒绝原病例、会话和附件路径，替换场号仍拒绝。切回甲场恢复访问，过期上下文读图被拒绝 | 同一跨场会话混合检索、历史引用定位与病例草稿采纳的组合验证 |
| 3 改派与复查 | [FarmAccessTest](../../backend/pighealth-boot/src/test/java/com/linyi/pighealth/FarmAccessTest.java) 的 manualPlanLifecycle、positionChangeFreezesExecution、reassignPreservesDeadlineAndOldOwnerLosesAccess 覆盖阻塞、复查结案、重开、位置变更与旧负责人失权 | manualPlanLifecycle 已验证两名养殖人员实际交接、拒绝旧版、继续跟进后完成第三版两人独立任务并结案。待补真机离线回填 |
| 4 知识与离线 | catalogPublication、privatePublication、manualPlanLifecycle 分别覆盖知识版本切换与人工流程。模型协议使用本地 HTTP 桩 | 真实模型质量、故障切换与端到端回放 |
| 5 管理与审计 | CrossFarmIT 拒绝平台身份读取业务对象。reportExports 覆盖平台脱敏审计下载及撤权 | 已核对接诊、专业确认、换版、受阻、改派、执行和结案的成功审计账号。待联查授权和知识发布 |

## 执行方法

使用 JDK 25、启用 vector 的独立 PostgreSQL 测试库和隔离 MinIO。配置 DB_URL、DB_USER、DB_PASSWORD 以及 MINIO_ENDPOINT、MINIO_USER、MINIO_PASSWORD、MINIO_BUCKET。仅在当前终端或本地忽略文件提供密钥。全量回归使用可回滚测试事务，独立 IT 跨线程提交数据，必须另建名称以 muzhi_qa_race_ 开头的临时库并隔离对象存储。测试结束后按环境管理流程清理合成数据。

```powershell
$env:PIGHEALTH_DB_TEST = 'true'
$env:PIGHEALTH_INGEST_TEST = 'true'
mvn -f backend/pom.xml clean verify
# 切换 DB_URL 至上述临时库后执行
mvn -f backend/pom.xml clean test "-Dtest=ConcurrentClaimIT,CrossFarmIT" "-Dsurefire.failIfNoSpecifiedTests=false"
```

V41 时常规回归通过 29 项，另两项 IT 于 V40 分别执行通过，均无跳过。核对 pighealth-boot 的 Surefire 报告是否实际执行，不能只看 Maven 退出状态。
