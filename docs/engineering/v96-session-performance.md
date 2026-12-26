# V96 会话锁与授权复核

## 竞争路径

以 `6f6c2c0` 为优化前版本。登录后的多数业务请求在服务事务内调用 [Access](../../backend/pighealth-system/src/main/java/com/linyi/pighealth/system/security/Access.java)。原先每次查询有效会话都对账号执行 `FOR SHARE`，对设备会话执行 `FOR UPDATE`，直到事务结束才释放。浏览器同一会话并行加载多个页面区块时，后续查询会等待前一请求的整个业务事务。使用多个不同会话压测时，无法单独检验这种排队。

## 变更和边界

- [会话查询](../../backend/pighealth-system/src/main/resources/mapper/system/AccessMapper.xml)对账号继续加共享锁。仅 GET 和 HEAD 可共享设备会话锁。其他请求仍在校验上下文前获得会话独占锁。未改变猪场锁、业务数据锁、命令回执、审批和写入事务。
- 同一行同时读取登录渠道，Cookie 鉴权减少一次数据库调用。校验渠道、预期会话和来源后才记录请求跟踪编号。显式要求 Web 的操作仍执行服务端渠道校验，Bearer 请求不会因客户端声明而获得 Web 权限。没有缓存跨请求身份、权限或猪场范围。
- 切换猪场、注销、解绑、替换会话和账号治理的入口均为写请求。后续若给 GET 或 HEAD 增加设备会话更新，应改为写接口，避免两个共享读者同时升级为写锁。
- 停用账号先修改账号再撤销会话。会话查询也先锁账号，防止停用事务与读者互相等待。读者等待期间若其他事务已提交变更，按 PostgreSQL [读已提交路径](https://www.postgresql.org/docs/current/transaction-iso.html#XACT-READ-COMMITTED)复核新状态。锁定后通过数据库实时时钟再次核对过期时间，避免使用锁等待之前的事务时间放行。

## 可复验条件

1. 使用专用空白测试库 `muzhi_qa_race_*`。仅在确认连接到该库后启用 `PIGHEALTH_DB_TEST=true`。测试会提交合成账号和会话，不能用于共享开发库、现有演示库或生产环境。
2. 从仓库根目录执行 `mvn -f backend/pom.xml -Pqa-it "-Dsurefire.failIfNoSpecifiedTests=false" "-Dtest=SessionLockIT,ApiSecurityControlTest,TriageTransferAccessTest,WebCookieSessionTest,MapperContractTest,ArchitectureContractTest" test`。
3. [SessionLockIT](../../backend/pighealth-boot/src/test/java/com/linyi/pighealth/SessionLockIT.java)通过两个数据库连接验证同会话 GET 和 HEAD 可以重叠，读者仍会阻止账号及会话更新，写请求与共享读锁冲突。使用 `pg_blocking_pids` 确认发生真实等待后再提交上下文切换、注销、停用、过期，检查等待者分别收到上下文变化或会话失效。另核对事务已开始后过期的请求不会放行。
4. [ApiSecurityControlTest](../../backend/pighealth-boot/src/test/java/com/linyi/pighealth/ApiSecurityControlTest.java)覆盖六种方法的锁选择、跨场和旧上下文拒绝、小程序令牌放入 Cookie 时拒绝读取及注销。对照真实客户端时同一会话和不同会话分开统计，报告吞吐、尾部时延、失败率和数据库等待。不能把减少一次查询等同于固定百分比的性能收益。
