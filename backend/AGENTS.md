# 后端开发

适用于 backend 全部 Maven 子模块。以下命令从仓库根目录执行。

## 模块与依赖

- 使用 `mvn -v` 核对 Maven 实际运行于 JDK 25。沿用 `com.linyi.pighealth` 包前缀、构造器注入和 [Spring Boot 4.1](../docs/engineering/decisions/0003-spring-boot-4.md)。MVC 与业务 JSON 读写暂用 Jackson 2，调整映射时运行 `MvcJsonCompatibilityTest`。
- boot 负责启动、配置与集成测试。common 仅放跨领域通用代码。system 负责身份与权限，farm 负责猪场与猪群，health 负责巡检异常，clinical 负责接诊病例，medicine 负责疾病兽药。
- knowledge 负责 JDocIndex 内嵌处理与知识生命周期，ai 负责在线编排。保持 ai 到 knowledge 的单向依赖。跨业务模块调用公开服务，避免直接读取其他模块的 Mapper。
- 模块内部统一 `controller/` → `service/`（有真实业务契约时使用 `service/impl/`）→ `mapper/`。Controller 仅处理 HTTP、参数绑定、协议返回，不直接依赖 Mapper、SQL、数据源或事务；服务实现负责业务规则、授权和事务。
- `entity/` 与业务物理表一一对应，新增表/字段时同步更新实体的 MyBatis-Plus 显式映射及中文注释；复合主键及需要行级权限的 SQL 不使用不受限的通用 CRUD。实体不可直接作为 API 响应。
- API 请求使用 `dto/` 中明确命名的 record/类；固定结构响应或关联查询使用 `vo/` 强类型投影。复杂动态聚合、兼容旧接口可以暂留必要 Map，新增固定字段不得使用裸 Map 替代 DTO/VO；禁止为填目录创建无调用的接口/类。
- 按实际职责设 `config/`、`exception/`、`security/`、`filter/`、`worker/`、`integration/`、`storage/`、`enums/`。不要为每个模块强行创建空包。跨业务模块调用公开服务或已有授权端口，禁止跨模块直接复用 Mapper。
- 写操作在服务层定义事务边界。授权覆盖按 ID 查询、列表、导出与写入路径。架构变更必须执行 `ArchitectureContractTest`、`MapperContractTest` 及对应真实数据库回归。

## 持久层规范（MyBatis-Plus）

- 业务持久层统一采用 MyBatis-Plus，按领域在对应模块内建立语义明确的 `XxxMapper.java` 与同名 `src/main/resources/mapper/<领域>/XxxMapper.xml`；服务层仅调用 Mapper，不直接拼接或执行 SQL。新增业务不再引入 JdbcTemplate / NamedParameterJdbcTemplate。
- 简单实体 CRUD 可按需采用 BaseMapper；复杂关联、权限过滤、锁、原子更新、批量处理及 PostgreSQL 特有语句写入 XML。参数使用 `#{...}` 绑定，禁止由客户端输入拼接 SQL 或通过通用 `${sql}` 逃逸。
- 迁移时保留事务边界、权限过滤、行锁、乐观锁、返回值与错误语义。PostgreSQL RETURNING 使用带 affectData 和 flushCache 的 select；测试覆盖 UUID、日期、空值和并发。测试夹具可保留独立 JDBC 校验作为对照。

- Web 与 Bearer 传输兼容：浏览器新端点仅返回非秘密会话元数据，HttpOnly Cookie 使用固定 8 小时服务端期限。Cookie 请求强制同源标记、写操作 Origin、客户端预期 sessionId 和原上下文权限；不从无效 Bearer 回退 Cookie，不把令牌放入 JSON、客户端缓存或日志。覆盖过期、撤销、陈旧标签及同源负向测试；生产 TLS 代理使用明确的 Web origin 配置。

## 数据与知识处理

- 新增迁移放在 [Flyway 目录](pighealth-boot/src/main/resources/db/migration)，检查已有最大版本号后递增。保留已经应用的历史脚本。涉及存量数据时检查升级路径与回退方案。
- 每次新增业务表和字段，必须在同一 Flyway 迁移中使用 PostgreSQL `COMMENT ON TABLE` / `COMMENT ON COLUMN` 添加简洁、准确的中文注释（新表及其全部字段、新增字段均不可遗漏）；字段含义变化同步更新注释。不得改动已应用迁移，使用新迁移修补。验收时通过 `obj_description`、`col_description` 检查受影响业务表和字段的非空中文注释，排除 Flyway 与扩展内部对象。详见 [数据库设计](../docs/database/database-design.md)。
- 使用 [DocumentProcessingService](pighealth-knowledge/src/main/java/com/linyi/pighealth/knowledge/service/DocumentProcessingService.java) 和专用执行器。保留有界队列、同目录单写入者约束。不要将请求参数直接当作本地文件路径。
- 解析、审核、发布分开验证。测试使用临时目录和合成文档。修改检索时覆盖无命中、未发布、越权、版本变更与引用回查。详见 [决策 0001](../docs/engineering/decisions/0001-embedded-index.md)。

## 验证

执行 `mvn -f backend/pom.xml clean verify`。默认 EmbeddedIndexTest 会实际处理文本。默认跳过 DatabaseSmokeTest。涉及迁移、数据源或启动链路时按 [README](../README.md) 启动本地依赖并启用数据库测试，检查测试报告中的跳过数量。新增业务行为要补充针对性的成功与失败用例，健康检查仅覆盖启动与基础连通性。
