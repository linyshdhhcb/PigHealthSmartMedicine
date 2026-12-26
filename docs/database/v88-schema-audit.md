# 牧知 V2 数据库逐表审查 · V88

审查基线为 v2 的 `d5dce23`，本机 PostgreSQL 17，2026-12-26。针对代码内的业务使用、结构冗余和合并风险。仅在临时容器中运行写入测试。开发库只读，未执行结构迁移、删除或业务数据修改。

**结论：未找到可以直接删除的业务表。优先去掉一个重复普通索引，厘清一组重复存储的方案字段，补齐一处只写不查的交接历史。** 如果目的是简化日常开发，先按下面的九个域分组查看。不要为了减少树状列表长度改变跨场约束和审计边界。

[逐表证据 CSV](v88-table-evidence.csv) 可按模块、空表、读写方法、外键和处理建议筛选。[现有数据库设计](database-design.md) 说明领域约束。本文的分组按业务用途，和 Maven 模块不完全对应。

## 1. 实际规模

| 功能域 | 业务表 | 本机有行 | 本机为空 |
|---|---:|---:|---:|
| 账号与组织 | 12 | 7 | 5 |
| 猪群与场舍，含手工环境数据 | 13 | 9 | 4 |
| 巡检与异常 | 14 | 6 | 8 |
| 病例与处置 | 16 | 9 | 7 |
| 防疫 | 6 | 5 | 1 |
| 药品与处方 | 10 | 0 | 10 |
| 知识与目录 | 19 | 8 | 11 |
| 问答与检索 | 10 | 2 | 8 |
| 待办审计与报表 | 11 | 5 | 6 |
| 合计 | **111** | **51** | **60** |

- public 下共有 112 张普通表。另一张 `flyway_schema_history` 记录 87 次成功迁移，最高 V88。库和仓库都没有 V77，不能仅凭跳号推断迁移失败。另有 35 个普通视图、3 个序列和 320 个索引。
- 巡检、病例、防疫、药品处方共 46 张。知识目录和问答检索共 29 张。平台还要支持跨场授权、历史复现、并发操作、弱网补传、附件回收等。一张表很少对应一个页面。
- 本机表及附属存储约 49.8 MiB，其中 `knowledge_chunk` 和 `document_artifact` 合计约 43.7 MiB，占约 88%。按 pg_total_relation_size 汇总，含索引和 TOAST，不含对象存储及离线索引文件。若担心容量，优先关注文档分块和解析产物的增长与保留策略。此样本不能预测生产负载。

## 2. 什么叫“使用过”

1. **应用路径。** 扫描 55 个 MyBatis XML 的 719 条有编号语句，展开 include，按 SQL 内容识别写入，包括 select 中的 RETURNING 和数据修改型 CTE。对照 Java 主源码的 Mapper 引用和方法调用。实体类、注释、迁移建表和测试代码不单独算业务入口。CSV 的 RIUD 依次表示直接读取、新增、更新、删除，属于静态分类，函数及视图另列。未做完整调用图证明，动态 SQL 的分支可达性仍需结合运行证据。
2. **数据库路径。** 核对 35 个视图的依赖、55 个非扩展函数、144 个非系统触发器和 265 条外键。106 张有 Mapper 直接插入路径，另外 5 张由触发器插入。其中 `reminder_delivery` 另有应用更新，所以按任意直接写入统计是 107 张。108 张有 Mapper 直接读取路径，2 张只通过视图参与业务判断，1 张没有找到业务回读。
3. **本机现状。** 用只读、一致性快照逐表 count(*)，清单只记有无。演示场没有处方和药品库存样本，不能据此删除整个用药模块。目录和知识库也不是同一种数据。
4. **运行证据。** 新建两个隔离测试库，使用临时 PostgreSQL 与 MinIO，启用数据库及文档摄取测试。常规回归 94 项，跨线程及集成测试 8 项，均通过，无跳过。分别有 108 和 55 张业务表出现元组插入，两组取并集覆盖 **111/111**。前一组未覆盖的 `health_file`、`evidence_retirement`、`triage_conflict` 在第二组命中。对照 pg_stat_statements 和 pg_stat_user_tables，后者的 n_tup_ins 包含测试准备、迁移、触发器及最终回滚的插入，不能当作线上调用量或提交行数。测试中访问过也不代表每张表的拆分都必要。
5. **复核方式。** 按 [本地验证脚本](../../scripts/verify-local.ps1) 的两个 Maven 阶段执行 qa-verify 与 qa-it。测试库从空库开始，完成后按表名合并下列统计，排除迁移表。共享环境不要重置统计。外部 BI、独立脚本、使用频率、生产慢查询和生产数据不在本次证据范围。

```sql
SELECT relname, n_tup_ins, n_tup_upd, n_tup_del
FROM pg_stat_user_tables
WHERE schemaname = 'public' AND relname <> 'flyway_schema_history'
ORDER BY relname;
```

### 间接使用和只写路径

| 表 | 证据 | 判断 |
|---|---|---|
| audit_change | capture_change 和 trace_field_job 记录变更 | 只查 Java insert 会漏掉 |
| adoption_warning | document_revision 变化触发 flag_withdrawn_adoptions | 临床记录引用的证据撤回后提示 |
| prevention_revision | prevention_target 触发 snapshot_prevention | 固化版本供派发、反馈追溯 |
| triage_conflict | work_item 触发 remember_triage_candidates | 并发抢接诊时识别原有候选人，避免越权披露 |
| reminder_delivery | notification 触发 enqueue_external_reminder | 应用更新发送结果和重试状态 |
| case_handover | current_confirmation 视图参与 checkPlan 等判断 | 交接可能使旧专业确认失效 |
| consultation_grant | active_consultation 视图参与 findCaseDetail 等判断 | 会诊权限取决于原授权，不能只保留邀请 |
| prevention_handover | PreventionService.handover 写入，V57 禁止修改，审计捕获变更。测试另有直接计数 | 未找到业务查询历史的 SQL。间接读审计快照不能完整替代原始交接原因 |

## 3. 建议按收益排序

### 第一批，低风险清理

- **邀请索引。** [V2](../../backend/pighealth-boot/src/main/resources/db/migration/V2__identity_and_farm.sql) 的普通索引 `pending_invitations` 与 [V4](../../backend/pighealth-boot/src/main/resources/db/migration/V4__grant_expiry.sql) 的唯一索引 `one_pending_invitation` 都是 btree(farm_id,target)，条件同为 status='PENDING'。本机唯一索引有效。优先保留唯一索引，复核查询计划与并发邀请测试后，另开迁移删除普通索引。不要改已执行的迁移。此项减少一个索引，不减少表。
- **防疫交接历史。** [V57](../../backend/pighealth-boot/src/main/resources/db/migration/V57__prevention_handover.sql) 按计划和版本去重。PreventionServiceMapper.findTargetHistory 读取版本、派发和执行，没有读交接表。建议在有权限的计划详情中按计划显示交接人、时间和原因，避免每个目标重复展示。验证原场、跨场、撤权、非管理养殖人员的可见性。除非明确取消交接留痕要求，不建议删除。
- **核对一个视图。** [V52](../../backend/pighealth-boot/src/main/resources/db/migration/V52__vet_verification.sql) 的 `vet_assignment` 是 role_grant 投影。35 个视图中唯独它未找到业务查询或其他视图依赖，测试与设计文档仍引用。实际权限路径使用 eligible_role_grant 等。核对外部查询后决定保留为核验视图或下线，删除它不会节省表数据空间。

### 第二批，先消除重复事实

**care_plan 与 plan_step。** [V41](../../backend/pighealth-boot/src/main/resources/db/migration/V41__plan_tasks.sql) 保留原始主指令，并将其复制为第一步。CaseService 创建方案后调用 insertFirstStep，再插入后续步骤。CaseServiceMapper 的详情仍读取方案头，签发和任务按步骤处理。content、feedback_required、worker_id、due_at 四列重复。当前 3 个方案均存在第一步，四列完全一致。约束校验草稿和期限，但没有完整保证两份内容永远相等。

建议保留两张表，先明确“原始主指令”与“第一步”在产品上是否始终同义。若同义，先用第一步投影兼容旧接口，检查签发、转栏、改派、历史版本、审计和多步骤顺序，再分阶段退出重复写入。若两者有独立意义，应明确字段语义和快照来源。将步骤并回方案会丢失一对多模型。

**account.admin 与 admin_grant。** 账号当前标志用于会话、收件箱和管理检查，授权记录保存授予与撤销过程。GovernanceService 同一流程维护两者。本机不一致数为 0。保留授权历史，优先覆盖管理员升降权、最后一名管理员保护、旧会话失效与引导初始化的一致性测试。不要只删其中一处权限判断。

### 第三批，按需求决定是否合并

| 候选 | 节省 | 判断和代价 |
|---|---:|---|
| health_signal_rule → farm | 1 张 | 最接近可直接内联的配置。需要保存未配置状态、两个阈值和独立并发版本。共用 farm.row_version 会放大无关冲突。当前建议保留 |
| case_handover + prevention_handover | 1 张 | 若以后要统一兽医交接工作台，先用 UNION ALL 视图。物理合并需要两种目标外键互斥、计划版本唯一约束和病例交接触发器分流。不建议仅靠 type 与 id 关联 |
| prevention_assignment + prevention_execution | 1 张 | 两者每版各最多一条，但派发与反馈发生时间、操作者不同。现有表均禁止修改。合成宽表要允许后续回填，合成事件表要引入分类型校验，收益低 |
| execution_verification → execution_record，adoption_warning → case_adoption | 各 1 张 | 核实或撤回发生在原记录生成之后。内联会改写受保护历史。保留 |
| user_profile → account | 1 张 | 验证、头像、资料更新与账号认证的读取范围和锁竞争不同。保留 |
| medicine_supply → medicine_stock_event | 1 张 | 采购可以在入库以后补登记，退供关联原收货。登记人不一定是库存操作人。合并可能破坏不可改流水，保留 |
| command_receipt + health_submission | 1 张 | 请求键按账号去重，现场事件键按场、账号和客户端事件去重。不同请求可补传同一事件，不能直接共用唯一键 |
| audit_event + audit_change | 1 张 | 失败事件可无行变化，一次成功请求可有多行变化。合并会重复事件或失去行级快照 |

这些是互相独立的评估项，不是待执行的删表清单。若确认不需要**手工环境数据**，才值得一起评估 farm_sensor 和 sensor_sample 及其导入、趋势、大屏和权限入口。此前排除真实设备协议及硬件联调，并不等于取消手工数据。

### 约束复核

- 265 条外键中有 108 条多列外键，83 条以 farm_id 开头。44 个唯一索引的键包含主键且不等于主键，全部被外键约束实际引用。它们用于限制同一猪场、版本或来源的关联，不能按“已有主键”批量删除。
- 发现 1 条未对历史数据完成验证的检查约束 `case_note.opinion_invitation_required`。[V65](../../backend/pighealth-boot/src/main/resources/db/migration/V65__opinion_invitation.sql) 明确允许旧意见在邀请不唯一时保持未绑定。本机历史不符数为 0。新写入仍受检查。其他环境先逐库核实，不应自动猜测旧邀请。
- 后续改动应先做隔离库迁移演练、回退方案、跨场拒绝测试和历史数据比对。以上均为建议，本次未实施。

## 4. 逐表判定

按模块列出代表性入口。方法名前省略 Mapper 后缀，例如 CaseService.findNotes 表示 CaseServiceMapper.xml 的 findNotes。完整入口和两套测试库计数见 [CSV](v88-table-evidence.csv)。本机有行仅代表本次快照。

### 账号与组织（12）

| 表 | 本机行 | 新增路径示例 | 读取路径示例 | 判断 |
|---|---|---|---|---|
| `account` | 有 | `GovernanceService.insertAccount` | `Access.findSession` | 登录主体，停用账号不能删除历史归属。 |
| `admin_grant` | 有 | `GovernanceService.insertAdminGrant` | `GovernanceService.findAccounts` | 授权区间可多次发生，不能只留账号布尔值。核对当前标志是否与未撤销授权一致。 |
| `device_session` | 有 | `IdentityService.insertSession` | `Access.findSession` | 多设备、撤销和切场版本独立。 |
| `identity_binding` | 有 | `WechatIdentity.insertBinding` | `WechatIdentity.binding` | 外部身份可解绑重绑，不能并成账号上的单个微信字段。 |
| `user_profile` | 空 | `UserProfile.ensure` | `Reminder.lockVerifiedEmail` | 头像、联系方式、验证状态分离，避免登录路径加载大字段和个人信息。 |
| `user_email_challenge` | 空 | `UserProfile.ensureChallenge` | `UserProfile.lockChallenge` | 账号维度的短期验证挑战，不能与长期资料一起读取。 |
| `email_code_quota` | 空 | `UserProfile.ensureQuota` | `UserProfile.cleanQuotas` | 收件目标限频与账号挑战键不同，同一目标可跨账号请求。 |
| `farm` | 有 | `GovernanceService.registerFarm` | `Access.lockActiveFarm` | 猪场是业务隔离根。 |
| `membership` | 有 | `GovernanceService.activateMembership` | `Access.findGrants` | 账号在猪场的成员身份与授权范围不同。 |
| `role_grant` | 有 | `GovernanceService.insertRoleGrant` | `GovernanceService.findActiveManager` | 同一成员可多角色、多区域、多时段。 |
| `invitation` | 空 | `GovernanceService.insertInvitation` | `GovernanceService.findInvitationByToken` | 邀请可过期、拒绝，未接受时没有正式成员关系。 |
| `manager_handover` | 空 | `HandoverService.insertHandover` | `HandoverService.findHandovers` | 管理权交接有独立流程，不同于兽医交接日志。 |

### 猪群与场舍（13）

| 表 | 本机行 | 新增路径示例 | 读取路径示例 | 判断 |
|---|---|---|---|---|
| `house` | 有 | `FarmService.insertHouse` | `AdvancedAnalytics.houseExists` | 场舍是授权范围，下面可有多个栏位。 |
| `pen` | 有 | `FarmService.insertPen` | `AdvancedAnalytics.daily` | 栏位可独立停用，是存栏和现场任务的定位键。 |
| `herd_batch` | 有 | `FarmService.insertBatch` | `FarmService.findBalances` | 同一批次可分多栏。 |
| `batch_balance` | 有 | `FarmService.initializeBalance` | `FarmService.findBalances` | 当前数量和并发版本，不能用无锁历史汇总代替。 |
| `stock_event` | 有 | `FarmService.insertCorrection` | `FarmService.closeAssignment` | 一次业务操作统一记录原因、时间和更正关系。 |
| `stock_entry` | 有 | `FarmService.insertStockEntry` | `FarmService.findCursorTime` | 调栏等单次操作有多条出入明细。 |
| `stock_review` | 空 | `StockReviews.insertReview` | `FarmService.findPendingDependencies` | 历史更正对下游业务的核查流程。 |
| `animal` | 有 | `AnimalService.insertAnimal` | `AnimalService.checkVersion` | 个体与耳标生命周期独立于栏位。 |
| `animal_assignment` | 有 | `AnimalService.insertAssignment` | `AnimalService.checkCapacity` | 在栏区间和进出来源，转栏不能覆盖历史。 |
| `animal_case` | 空 | `AnimalService.linkCase` | `AnimalService.findCandidates` | 个体与病例关联，不能按当前栏位推测历史病例。 |
| `animal_weight` | 有 | `AnimalService.weigh` | `AnimalService.weights` | 同一个体有多次称重，关联当时在栏记录。 |
| `farm_sensor` | 空 | `Sensor.register` | `Sensor.list` | 手工导入的测点档案；无硬件不等于无需导入来源。 |
| `sensor_sample` | 空 | `Sensor.recordSample` | `Sensor.list` | 同一测点多次采样；若明确取消手工导入再连同测点一起评估下线。 |

### 巡检与异常（14）

| 表 | 本机行 | 新增路径示例 | 读取路径示例 | 判断 |
|---|---|---|---|---|
| `inspection_plan` | 有 | `InspectionService.insertPlan` | `AdvancedAnalytics.daily` | 计划可派生多次巡检及版本。 |
| `inspection_task` | 有 | `InspectionDispatch.issueTaskAndWorkItem` | `AdvancedAnalytics.daily` | 任务可能未执行、改派或取消。 |
| `inspection_record` | 有 | `RecordService.insertRecord` | `BusinessFacts.capture` | 每任务最多一份结果，现场事实与可变派工状态分开。 |
| `inspection_correction` | 空 | `RecordService.insertCorrection` | `CaseService.findSources` | 原始巡检记录不覆盖，更正可单独追溯。 |
| `incident` | 有 | `IncidentService.insertIncident` | `AdvancedAnalytics.daily` | 临时上报不一定有巡检，巡检也可有多条异常。 |
| `incident_event` | 有 | `TriageService.insertEvent` | `IncidentService.findEvents` | 接诊、转交、分流等时间线事件。 |
| `incident_supplement` | 空 | `IncidentService.insertSupplement` | `CaseService.findSources` | 补充说明有独立作者和附件，不是每个事件都附带证据。 |
| `health_file` | 空 | `EvidenceStore.insertFile` | `CaseService.findFiles` | 附件可先于业务提交，按关联对象授权。 |
| `evidence_retirement` | 空 | `EvidenceCleanup.retireUnbound` | `Access.wasRetired` | 附件撤回后要识别旧回执并清理存储对象。 |
| `health_submission` | 有 | `FieldStore.insertSubmission` | `FieldStore.findSubmission` | 跨请求的客户端事件去重，与请求幂等键的作用域不同。 |
| `vet_shift` | 空 | `IncidentService.insertShift` | `IncidentService.findShifts` | 值班排期不等于长期兽医资格。 |
| `triage_conflict` | 空 | `函数 remember_triage_candidates` | `TriageService.findConflictWinner` | 并发接诊的原候选人和版本，不能只查当前负责人。 |
| `health_signal_rule` | 空 | `HealthSignal.configure` | `HealthSignal.scan` | 每场可选阈值和独立版本；与猪场主档配置变更权限不同。 |
| `health_signal` | 空 | `HealthSignal.scan` | `HealthSignal.entries` | 一条规则可产生多次预警、定位和转办。 |

### 病例与处置（16）

| 表 | 本机行 | 新增路径示例 | 读取路径示例 | 判断 |
|---|---|---|---|---|
| `clinical_case` | 有 | `TriageService.insertCase` | `AnimalService.findCases` | 稳定病例编号和当前责任人，重开时仍沿用。 |
| `case_round` | 有 | `FollowUpService.insertRound` | `AdvancedAnalytics.daily` | 每轮开结案信息及复查上下文。 |
| `case_incident` | 有 | `TriageService.insertCaseIncident` | `AdvancedAnalytics.daily` | 一案多来源，保留解除关联时间。 |
| `case_note` | 有 | `CaseService.insertAiNote` | `AdvancedAnalytics.diseases` | 病程、专业确认、会诊意见共享记录结构，已有合理复用。 |
| `case_follow_up` | 有 | `FollowUpService.insertFollowUp` | `CaseService.findReviews` | 复查决定参与状态流转，不能降为自由文本。 |
| `case_handover` | 空 | `InboxService.insertCaseHandover` | `视图 current_confirmation` | 交接时间参与专业确认有效性判定，不只是审计。 |
| `case_disease_assessment` | 空 | `CaseDisease.insert` | `AdvancedAnalytics.diseases` | 主要疾病归类需保留变更历史。 |
| `consultation` | 空 | `CaseService.insertConsultation` | `CaseService.findConsultations` | 邀请及期限可单独撤销。 |
| `consultation_grant` | 空 | `CaseService.insertConsultGrants` | `视图 active_consultation` | 会诊绑定原授权集合，撤权后新授权不能自动复活旧邀请。 |
| `care_plan` | 有 | `CaseService.insertPlan` | `CaseService.checkPlan` | 方案头重复首步四字段，应明确首步唯一事实来源。 |
| `plan_step` | 有 | `CaseService.insertAdditionalStep` | `CaseService.checkPlan` | 每版支持多步骤，保留明细，去掉与方案头的重复维护。 |
| `execution_task` | 有 | `CaseService.insertTasksAndWork` | `CaseService.reopenTaskWork` | 草稿阶段未派工，任务独立流转和改派。 |
| `execution_record` | 有 | `ExecutionService.insertExecutionRecord` | `CaseService.findExecutionHistory` | 开始、部分完成、受阻等均可多次记录。 |
| `execution_verification` | 空 | `ExecutionService.verifyRecord` | `CaseService.findTasks` | 只有特定历史反馈需核实，独立核实人且禁止覆写原记录。 |
| `case_adoption` | 空 | `CaseService.insertAdoption` | `CaseService.findNotes` | 明确选择的依据和采纳人，独立不可改动。 |
| `adoption_warning` | 空 | `函数 flag_withdrawn_adoptions` | `CaseService.findNotes` | 两列一对一，但撤回提醒晚于不可变采纳记录产生。 |

### 防疫（6）

| 表 | 本机行 | 新增路径示例 | 读取路径示例 | 判断 |
|---|---|---|---|---|
| `prevention_plan` | 有 | `PreventionService.insertPlan` | `AdvancedAnalytics.daily` | 计划统管多个目标及负责人。 |
| `prevention_target` | 有 | `PreventionService.insertTarget` | `AdvancedAnalytics.daily` | 当前可执行数量与状态按栏位区分。 |
| `prevention_revision` | 有 | `函数 snapshot_prevention` | `PreventionService.findTargetHistory` | 调整时间窗、地点和剩余量时固化版本。 |
| `prevention_assignment` | 有 | `PreventionService.insertAssignment` | `PreventionService.findTargetHistory` | 每版最多一次派发，可派发未执行，派发人与执行人职责分离。 |
| `prevention_execution` | 有 | `PreventionService.insertExecution` | `DigitalScreen.trend` | 每版最多一次执行，与历史版本绑定，避免重复累计。 |
| `prevention_handover` | 空 | `PreventionService.insertHandover` | `无业务回读` | 仅见追加写入和审计，未见业务回读。优先补交接历史查询。 |

### 药品与处方（10）

| 表 | 本机行 | 新增路径示例 | 读取路径示例 | 判断 |
|---|---|---|---|---|
| `prescription` | 空 | `PrescriptionService.insertPrescription` | `FarmService.findPendingDependencies` | 处方头独立版本、有效期、签发及库存策略。 |
| `prescription_line` | 空 | `PrescriptionService.insertLine` | `PrescriptionService.findMedicineIds` | 一张处方有多个药品要求。 |
| `prescription_review` | 空 | `PrescriptionService.insertReview` | `PrescriptionService.checkReviewTime` | 申请人与复核人分离，独立不可变结论。 |
| `prescription_event` | 空 | `PrescriptionService.insertEvent` | `PrescriptionService.findVisiblePrescriptions` | 签发、执行、暂停等事件链。 |
| `prescription_lot` | 空 | `PrescriptionService.insertLot` | `PrescriptionService.findVisiblePrescriptions` | 记录实际包装批号；不能由库存流水补造旧执行证据。 |
| `prescription_stock_action` | 空 | `PrescriptionStock.insertAction` | `PrescriptionService.findVisiblePrescriptions` | 记录执行核算、历史未追踪和更正原因，可关联多条库存变动。 |
| `medicine_stock_lot` | 空 | `Inventory.insertLot` | `DigitalScreen.medicine` | 药品批次库存及并发版本。 |
| `medicine_stock_event` | 空 | `Inventory.insertEvent` | `DigitalScreen.medicine` | 药品增减、冲正及来源流水。 |
| `medicine_stock_threshold` | 空 | `InventoryOverview.insertThreshold` | `InventoryOverview.groups` | 按猪场、药品和单位配置，不是单批次属性。 |
| `medicine_supply` | 空 | `Inventory.supply` | `Inventory.receipts` | 入库后可另行补登采购；退供要关联原收货，登记人可能与入库人不同。 |

### 知识与目录（19）

| 表 | 本机行 | 新增路径示例 | 读取路径示例 | 判断 |
|---|---|---|---|---|
| `knowledge_base` | 有 | `KnowledgeService.insertBase` | `KnowledgeService.findBase` | 可见性及知识库边界。 |
| `knowledge_source` | 有 | `KnowledgeService.upsertSource` | `Catalog.lockEvidenceSources` | 来源稳定键和发布可见性，允许多次修订。 |
| `knowledge_file` | 有 | `KnowledgeService.insertFile` | `KnowledgeService.findFile` | 原件可先上传，权限、摘要与存储生命周期独立。 |
| `document_revision` | 有 | `KnowledgeService.insertRevision` | `CaseService.lockCitationDocuments` | 标题、主题、有效期及原件的版本化关联。 |
| `document_artifact` | 有 | `IndexWorker.insertArtifact` | `DocumentReviews.findArtifact` | 解析大字段与具体成功任务关联，不应挂入高频版本列表。 |
| `index_job` | 有 | `KnowledgeService.insertJob` | `Dashboard.latestJobs` | 多次尝试、租约、工作进度和失败恢复。 |
| `knowledge_chunk` | 有 | `IndexWorker.insertChunks` | `DocumentReviews.findChunks` | 一份文档多个分块，定位引用证据。 |
| `chunk_embedding` | 空 | `Publications.insertEmbedding` | `KnowledgeSearch.findNearest` | 分块与构建关联，同一内容可按模型重建。 |
| `index_build` | 空 | `Publications.insertBuild` | `KnowledgeSearch.findCandidates` | 发布前验证及模型维度，允许多代索引。 |
| `review_assignment` | 空 | `DocumentReviews.insertAssignment` | `DocumentReviews.cancelPriorWork` | 复核指派可过期、撤销、重派。 |
| `document_review` | 空 | `DocumentReviews.insertDecision` | `KnowledgeService.findJob` | 每次指派至多一份结论，证据引用需保留。 |
| `active_publication` | 空 | `Publications.upsertPublication` | `KnowledgeService.findJob` | 当前生效指针，避免每次检索重放全部发布事件。 |
| `publication_event` | 空 | `Publications.insertPublicationEvent` | `KnowledgeService.findJob` | 发布、撤回和替换的不可逆历史。 |
| `catalog_category` | 空 | `Catalog.upsertCategory` | `AdvancedAnalytics.diseases` | 目录按种类复用分类，行少不代表无独立标识。 |
| `catalog_entry` | 空 | `Catalog.insertEntry` | `Catalog.lockEntry` | 疾病或兽药的稳定编码。 |
| `catalog_revision` | 空 | `Catalog.insertCatalogRevision` | `AdvancedAnalytics.diseases` | 同一编码的多个版本，处方引用准确版本。 |
| `catalog_evidence` | 空 | `Catalog.insertEvidence` | `Catalog.findPlatformCatalog` | 目录版本与知识证据的多对多关联。 |
| `health_article` | 有 | `HealthArticle.insert` | `HealthArticle.count` | 编辑和发布状态独立于需复核的知识来源。 |
| `health_article_image` | 空 | `ArticleImage.insert` | `ArticleImage.find` | 文章图片有独立上传与内容鉴权，不应与临床附件混存授权。 |

### 问答与检索（10）

| 表 | 本机行 | 新增路径示例 | 读取路径示例 | 判断 |
|---|---|---|---|---|
| `model_profile` | 有 | `ModelRegistry.insertProfile` | `Conversations.findMessages` | 模型配置版本、用途及可见范围。 |
| `model_call` | 有 | `ModelRegistry.insertModelCall` | `ModelRegistry.findCalls` | 独立记录每次调用和费用，问答可包含多个调用。 |
| `ai_conversation` | 空 | `Conversations.insertConversation` | `AnswerWorker.claimRun` | 多轮上下文和访问权限。 |
| `ai_message` | 空 | `Conversations.insertAnswer` | `AnswerWorker.claimRun` | 消息顺序、作者及内容。 |
| `answer_run` | 空 | `Conversations.insertRun` | `AnswerWorker.claimRun` | 生成任务有状态、失败和反馈，不是每条消息都有。 |
| `message_citation` | 空 | `AnswerWorker.insertCitation` | `AnswerWorker.findVisibleHistory` | 一条消息可引用多个知识片段。 |
| `business_evidence` | 空 | `BusinessFacts.capture` | `BusinessFacts.findEvidence` | 只对涉及业务的回答保存时点与事实，受病例权限约束。 |
| `retrieval_experiment` | 空 | `RetrievalExperiments.insertExperiment` | `RetrievalExperiments.findExperimentProfile` | 检索对照实验主记录。 |
| `retrieval_probe` | 空 | `Publications.insertProbe` | `Publications.findProbeResult` | 按索引构建记录探测问题和结果，不与实验抽检混作一类。 |
| `citation_sample` | 空 | `RetrievalExperiments.insertSample` | `RetrievalExperiments.findSamples` | 引用抽检有独立评审，不等于所有引用本身。 |

### 待办审计与报表（11）

| 表 | 本机行 | 新增路径示例 | 读取路径示例 | 判断 |
|---|---|---|---|---|
| `work_item` | 有 | `CaseService.insertConsultWork` | `AdvancedAnalytics.daily` | 一件工作流转多次，可能归个人或队列。 |
| `notification` | 有 | `ExecutionService.notifySupervisor` | `InboxService.canRemind` | 多人接收同一工作事件，阅读状态各自独立。 |
| `reminder_subscription` | 空 | `Reminder.subscribe` | `OperationFailures.findReminderFailures` | 订阅同意、通道和撤回生命周期。 |
| `reminder_delivery` | 空 | `函数 enqueue_external_reminder` | `OperationFailures.findReminderFailures` | 外部发送状态及失败重试，不等于站内已读。 |
| `wechat_once` | 空 | `WechatIdentity.authorize` | `WechatIdentity.take` | 一次授权与消费受微信绑定约束，不能推导为长期同意。 |
| `audit_event` | 有 | `Access.insertAudit` | `History.findHistory` | 操作结果包含失败和拒绝，可能没有行变化。 |
| `audit_change` | 有 | `函数 capture_change` | `History.findHistory` | 一次操作可改变多行，按请求标识关联。 |
| `command_receipt` | 有 | `Access.insertReceipt` | `Access.findReceipt` | 请求级幂等保护，不能只靠审计记录。 |
| `report_permission` | 空 | `ReportExports.insertPermission` | `ReportExports.findEnabledPermission` | 导出权限可撤销，影响后续下载。 |
| `report_export` | 空 | `ReportExports.insertExport` | `ReportExports.findExports` | 导出请求及权限快照，失败时可能没有文件。 |
| `export_object` | 空 | `ReportExports.insertExportObject` | `ReportExports.findExportObject` | 文件可有未发布对象，唯一限制只约束已发布对象。 |
