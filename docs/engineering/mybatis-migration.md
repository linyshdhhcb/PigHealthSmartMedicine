# MyBatis-Plus 持久层迁移

目标：保留业务、数据库结构、接口和事务语义，将生产 Java 的 JdbcTemplate / NamedParameterJdbcTemplate 数据访问统一迁移到按领域划分的 Mapper.java 与 Mapper.xml。禁止空 Mapper 或任意 SQL 转发。测试夹具可保留 JDBC 作为独立断言。

| 模块 | 初始直接或间接 JDBC 数据访问类数 | 已迁移 | 状态 |
|---|---:|---:|---|
| medicine | 1 | 1 | 通过库存 API 和并发测试 |
| system | 12 | 12 | 122 条映射；专项回归 15/15 |
| farm | 6 | 6 | 89 条映射；完整 53/53 业务回归 |
| health | 7 | 7 | 61 条映射；13/13 业务及证据清理测试 |
| clinical | 7 | 7 | 175 条映射；完整 53/53 业务回归 |
| knowledge | 5 | 5 | 103 条映射；8/8 文档与向量检索测试 |
| ai | 6 | 6 | 58 条映射；全量最终验证通过 |
| 合计 | 44 | 44 | 全部完成：619 条真实映射 |

## 第一批验证

- MyBatis-Plus 3.5.16，跨模块 XML 扫描，PostgreSQL UUID TypeHandler，语句级缓存，保留空值字段。
- InventoryMapper.java / InventoryMapper.xml：11 个真实映射语句，保留农场隔离、行锁、版本 CAS、RETURNING 和冲销流水。Service 无 JdbcTemplate。
- 隔离 V71 库：FarmAccessTest#medicineInventoryLedger、ConcurrentClaimIT#medicineInventoryConcurrentIssue 均通过（2/2，零失败、零跳过）。
- 不重启当前 V70 主应用，不修改 V71 或业务数据。尚未全量回归。

## 第二批验证（system）

- 12 对 Mapper.java / Mapper.xml，122 个映射语句 ID 全量配对；无直接 JdbcTemplate。用户认证、授权、租约、审计、交接、通知和幂等查询全部落在 XML，动态可见性使用固定 if、choose、include。
- 前 8 类专项回归 9/9 通过；核心 Access 迁移后的完整 FarmAccessTest 53/53 通过。其余 3 类（治理、交接、待办）迁移后 15/15 专项回归通过；均为独立 V71 QA 库且零失败、零跳过。
- 尚需在全量迁移结束后统一回归所有测试和竞态验收，不将上述重复测试相加作为用例总量。

## 第三批验证（farm）

- 6 对 Mapper.java / Mapper.xml，89 条映射 ID 全量配对；猪只、报表文件、存栏复核、驾驶舱、导出和场舍全部迁移。动态表选择使用固定 choose 分支，不接受任意表名；时间游标保留原事件排序及批次边界。
- 前三类 6/6 专项，全部六类迁移后完整 FarmAccessTest 53/53 通过；均零失败、零跳过。
- 扩展盘点：原 40 个为直接 JDBC import 类，health 另有 4 个通过 FieldStore.db / one 间接访问的业务类，总计调整为 44，确保不漏迁。

## 第四批验证（health）

- 7 对 Mapper.java / Mapper.xml，61 个 SQL 映射 ID 配对。移除 FieldStore 通用 JDBC 及字符串 SQL 接口，保留各领域具名 Mapper 与原角色授权、回执幂等和证据清理事务。
- 12 个巡检、异常、记录、回执和报表业务测试，1 个 CrossFarmIT#retireOnlyAbandonedPhotos 真实证据清理故障与锁竞争测试，13/13 通过、零失败、零跳过。原 JDBC 独立断言保留；仅适配测试构造参数。

## 第五批验证（clinical）

- 7 对 Mapper.java / Mapper.xml，175 个 SQL 映射 ID 全量配对，分诊、病例、处方、复查、执行、防疫全域迁移。保留角色、版本、行锁、证据采纳与处方审核语义，无通用 SQL 参数。
- 第一批 4 类 10/10 专项通过；全部 7 类迁移后完整 FarmAccessTest 53/53 通过，零失败和零跳过。

## 第六批验证（knowledge）

- 5 对 Mapper.java / Mapper.xml，103 个映射 ID 配对；文档导入、审核、目录、索引和发布全部迁移。分块批量写入保留 100 条批次及同一事务，向量使用明确 PostgreSQL vector 转换。
- 知识库权限、真实文档生命周期、私有发布、目录发布、重索引、模型故障、混合证据和病例采纳 8/8 通过，零失败、零跳过。

## 最终验证（2026-12-25）

- AI 6 对 Mapper.java / Mapper.xml，58 条映射。会话、问答任务、业务证据、检索、模型配置、检索实验全部迁移。UUID 列表采用固定 foreach 参数绑定，向量沿用 PG vector，业务授权与模型可见性保留。
- 全部 44 对 Mapper、619 条 XML 映射静态 ID 配对。生产 Java 中无 JdbcTemplate、NamedParameterJdbcTemplate、通用原始 SQL 或直接 JDBC 语句执行；原独立测试夹具保留 JDBC 断言。
- 新增 MapperContractTest：实际 Spring Boot 的 MybatisConfiguration 注册 44 个业务 Mapper，619 个方法均绑定真实 XML。不是只验证文件存在。
- 全新 PostgreSQL QA 库运行 Flyway V1–V71，Maven verify 62/62 通过（包含 53 项业务回归、Mapper 契约及健康检查），专用 QA 竞态、跨场、移动重放、存储恢复 8/8 通过。合计最终 70/70，无失败、无跳过。
- 构建实际 JAR 在独立 QA 端口启动，HTTP 健康 UP，数据库 V71；停止本次 QA 实例后确认用户原主应用继续 UP、主库仍 V70。未重启主应用、未推送代码。

## 每批完成标准

1. 逐类核对 JDBC 调用、动态 SQL、行映射及结果类型。XML 使用明确的语句 ID、参数名、resultMap/resultType；安全的动态片段使用 if/choose/foreach，不允许通用 SQL 字符串参数。
2. Service 保留业务校验、权限、事务、异常转换。原始查询谓词、锁和原子性不得弱化。简单实体 CRUD 可使用 BaseMapper；复杂查询与写入使用 XML。
3. 测试正向、跨场、未授权、并发、重复请求、空值、错误语义。PostgreSQL UUID、时间、JSONB、向量及 RETURNING 必须实际测试。
4. 每批只提交本批文件，保留用户无关改动。最终生产源码 JDBC 访问归零，Mapper 方法与 XML 实际绑定，完整数据库集成测试、并发测试、构建和隔离应用启动验证通过后才可称完成。
