# PostgreSQL 数据库设计

## V97 官网会话

[迁移 V97](../../backend/pighealth-boot/src/main/resources/db/migration/V97__portal_conversations.sql) 增加两张个人数据表。官网账号可以没有猪场归属，原工作台会话仍强制关联猪场。

- `portal_conversation` 保存标题、版本、轮数和时间，按账号和最近更新时间索引。改名及新增轮次递增版本。删除须匹配属主和版本，级联删除所属轮次。
- `portal_turn` 通过 `(owner_id, conversation_id)` 复合外键绑定属主，`(owner_id, request_id)` 保证账号内幂等，`(conversation_id, sequence_no)` 约束顺序。JSONB 保存请求时的会话和版本、最终答案、引用及证据摘要。读取时核对当前可见性与原文摘要。

生成期间不持有数据库事务，最终用短事务复核会话与来源、检查版本并原子写入。无需回填。演示快照不含个人历史。升级前备份，回退应用时保留新增表并关闭新入口，避免丢失个人问答。

## V93–V96 增量

- V93 在 farm_change_request 记录申请、原场版本及独立审批回执。work_transfer 记录原工作项版本、双方和 24 小时接收期限。各对象仅允许一条开放记录，接收前重验当前授权。审计投影不含交接正文。
- V94 在 stock_event 追加现场时间和出栏类别，两项均允许历史未知，记账时间仍决定存栏。health_signal_rule 标记扫描进度。
- V95 在 review_assignment 记录拟续审期限，retrieval_probe 保留候选与线上对照。原批准与引用继续可追溯。
- V96 在 farm_correction 追加更正事实，current_animal_case 过滤已撤销的病例关联，保留原始记录。变更文件位于[迁移目录](../../backend/pighealth-boot/src/main/resources/db/migration/)。

以 [业务流程](../product/business-flows.md)、[权限矩阵](../product/user-roles.md) 和 [系统边界](../architecture/system-design.md) 为依据。本文记录逻辑模型与关键物理约束。实际数据库结构以 [Flyway 迁移目录](../../backend/pighealth-boot/src/main/resources/db/migration) 为准；以下逻辑模型包含规划项，示例 SQL 不直接作为完整迁移执行。

## 1. 约定与隔离

- 单库 PostgreSQL 17。建议新建业务 schema `app`，扩展保留原位置。业务代码使用限定表名。迁移所有者、运行账号、只读诊断账号分离。开发环境当前使用的数据库所有者不能直接作为生产运行账号。
- 表名使用小写下划线。默认主键 `id uuid` 由服务端生成，编号 code 单独展示。引用列为 uuid。状态和代码用 text 配合 CHECK 或字典外键。业务日用 date，实际时刻用 timestamptz，场保存 IANA 时区。保存 happened_at、received_at 和必要的原时区快照。
- 下文 F 表强制 `farm_id NOT NULL`，G 表为跨场基础对象，S 表通过 `space_id NOT NULL` 区分公共或场内。各 F 表除主键外建立 UNIQUE(farm_id,id)。子表用 FOREIGN KEY(farm_id,parent_id) 指向同场父对象。S 表同理。不能只校验目标 id 存在。
- 普通字段默认必填，? 表示可空或仅在某状态有值。U 表示唯一，F 表的 U 默认含 farm_id，S 表的 U 默认含 space_id。涉及可空唯一值时明确使用局部唯一索引或 NULLS NOT DISTINCT。参见 [PostgreSQL 约束](https://www.postgresql.org/docs/17/ddl-constraints.html)。
- 可变记录带 created_at、created_by、updated_at、updated_by、row_version bigint。事件、审核、执行和更正只追加，通过 supersedes_id 或逆向流水更正。历史引用使用 RESTRICT。只对可重建派生物考虑级联清理。
- 头数为 integer，余额非负、变动量非零、成对转移数量相等。需精确计算的数量使用 numeric(18,6) 与单位代码。区间用半开边界。JSONB 用于不可变证据、原文坐标、脱敏差异和输入配置快照，不承担成员关系、授权判断或关键状态。
- F 与 S 跨域引用通过明确的空间映射校验。私有空间必须属于当前场，公共空间仅允许引用已发布内容或显式分配的复核任务。任何 file_id、message_id、task_id 均需追溯到业务对象，不能仅按标识直接取数。

### 当前物理结构与中文注释

- [V70](../../backend/pighealth-boot/src/main/resources/db/migration/V70__medicine_inventory.sql) 新增药品批号库存表 `medicine_stock_lot` 和实物流水表 `medicine_stock_event`。V70 的业务基表位于 `public`，共 96 张表、838 个字段；本节逻辑设计中的 `app` schema 是规划而非当前部署。
- [V71](../../backend/pighealth-boot/src/main/resources/db/migration/V71__schema_zh_comments.sql) 为上述全部业务基表和字段补充中文注释，共 934 条 `COMMENT ON`；不改变表结构、约束或业务数据。Flyway 自身的历史表及扩展内部对象不计入业务覆盖范围。
- [V72](../../backend/pighealth-boot/src/main/resources/db/migration/V72__health_articles.sql) 新增健康科普文章表 `health_article`（13 字段并完整添加中文注释），独立于 RAG；V72 共 97 张业务基表、851 字段。详见 [文章模块](../api/articles.md)。
- 新建业务表、新增字段时，必须在同一个 Flyway 迁移中为表和每个新增字段写简洁、准确的中文注释。字段含义变化时同步更新注释；禁止修改已应用的历史迁移，使用新的迁移补充遗漏。
- PostgreSQL 使用 `COMMENT ON TABLE`、`COMMENT ON COLUMN`，不使用 MySQL 的内联 `COMMENT` 语法。表注释描述业务用途，字段注释描述实际含义；状态、单位、时间语义有必要时简短注明。
- 验收：检查迁移成功，并使用 PostgreSQL 系统目录的 `obj_description`、`col_description` 确认受影响的表和字段均有非空中文注释；不要只统计 SQL 文本中的注释条数。后端执行规则见 [后端开发指南](../../backend/AGENTS.md)。

示例（仅示意语法）：

~~~sql
COMMENT ON TABLE public.medicine_stock_lot IS '药品批号库存';
COMMENT ON COLUMN public.medicine_stock_lot.balance IS '当前库存量';
~~~

## 2. 组织与授权（B01、B11）

```mermaid
erDiagram
    ACCOUNT ||--o{ DEVICE_SESSION : owns
    ACCOUNT ||--o{ MEMBERSHIP : joins
    FARM ||--o{ MEMBERSHIP : includes
    FARM o|--|| ACCESS_SPACE : maps
    MEMBERSHIP ||--o{ ROLE_GRANT : receives
    ROLE ||--o{ ROLE_GRANT : defines
    ROLE ||--o{ ROLE_PERMISSION : allows
    PERMISSION ||--o{ ROLE_PERMISSION : action
    ROLE_GRANT ||--o{ GRANT_AREA : covers
    FARM ||--o{ HOUSE : owns
    HOUSE ||--o{ PEN : contains
    HOUSE ||--o{ GRANT_AREA : limits
```

| 表 | 关键字段 | 约束和用途 |
| --- | --- | --- |
| G account | login_norm, password_hash?, status, auth_epoch, disabled_at? | U(login_norm)。凭据重置、全端退出和停用递增版本 |
| G identity_binding | account_id, provider, client_id, subject, revoked_at? | 生效期间 U(provider,client_id,subject)。解绑撤销关联设备会话 |
| G device_session | account_id, binding_id?, token_digest, device_key, active_space_id?, context_epoch, expires_at, revoked_at? | U(token_digest)。仅存不可用作认证的摘要。切场递增上下文版本 |
| G farm | code, name, timezone, status, access_epoch | U(code)。筹备、启用、冻结、受限。冻结即时阻断本场 |
| G access_space | kind, farm_id?, visibility_epoch | PLATFORM 对应唯一公共空间，FARM 对应唯一非空 farm_id。CHECK 校验配对，U NULLS NOT DISTINCT(farm_id) |
| G role / permission / role_permission | role.code, role.domain, permission.code, role_id, permission_id | 两类代码各自唯一。关联表 U(role_id,permission_id)。平台与猪场角色分域 |
| G platform_grant | account_id, role_id, granted_by, revoked_at? | 仅平台角色，生效中同账号同角色唯一。禁止自行授予 |
| F membership | account_id, status, joined_at?, ended_at?, grant_epoch | U(account_id)。退场保留主记录，重新加入创建新的授权记录，不能复活旧授权 |
| F role_grant | membership_id, role_id, scope_kind, valid_from, valid_to?, revoked_at?, granted_by | 一条授予绑定一个角色及一种范围。已有有效授权变更时终止旧记录，不覆盖历史 |
| F grant_area | grant_id, house_id, pen_id? | 舍级覆盖下属栏。栏级外键同时含 house_id。U NULLS NOT DISTINCT(grant_id,house_id,pen_id) |
| F vet_assignment | grant_id, farm_id, membership_id, house_id?, pen_id?, verified_by, verified_at, valid_to?, revoked_at? | [V52](../../backend/pighealth-boot/src/main/resources/db/migration/V52__vet_verification.sql) 视图复用角色授权的授予人、范围和有效期，任职核验时间来自邀请或本次授权。eligible_role_grant 排除无核验记录的兽医授权，调用方继续检查时效、账号与成员状态。过期拒绝签发，失去合资格负责人的在办任务按交接规则处理 |
| F invitation / invitation_role | target_identity_digest, token_digest, purpose, status, expires_at, accepted_by?, accepted_at? / invitation_id, role_id, scope_kind | 令牌摘要全局唯一。邀请区域明细 invitation_area 绑定 invitation_role 和舍栏，接受时重新核验 |
| F handover | from_member_id?, to_member_id?, kind, status, nominated_by, confirmed_by?, effective_at? | 管理者任命、交接与紧急替代。首任无前任。关联事项由 handover_item 逐条登记前后责任人 |
| G account_challenge | account_id, purpose, secret_digest, expires_at, consumed_at? | 绑定、激活或找回密码的一次性凭据，原子消费，不保存明文 |

**首任与末任**。开场事务建立 farm、对应空间、首任邀请。接受时锁定 farm 与 invitation，验证目标身份、用途、有效期和未消费状态，建立成员和授予后启用。变更管理者先锁场再算变更后的有效人数。紧急账号停用优先，缺管理者时场转受限。最后一名平台管理员由平台空间行串行化保护。

**同一授权内求交**。候选记录先限定场。对当前成员的有效 role_grant 做 EXISTS，在同一 grant_id 下检查角色动作以及 ALL、AREA、SELF 或 ASSIGNED 对象匹配。AREA 无明细时拒绝。会诊、专项复核按指定对象单独查授权。再检查资格、本人禁审、当前责任人和状态。批次分布在多个舍时按可见栏位汇总，可见部分不得冒充全场总数。

## 3. 场舍与批次（B02）

| 表 | 关键字段 | 约束和用途 |
| --- | --- | --- |
| F house / pen | code, name, status / house_id, code, status | 各自场内唯一编码。pen 另设 U(house_id,id)，有存栏不允许停用 |
| F herd_batch | code, status, opened_at, archived_at?, source_note? | U(code)。余额汇总为当前头数，不维护第二份可写总数 |
| F batch_balance | batch_id, pen_id, head_count, location_version | U(batch_id,pen_id)，CHECK(head_count >= 0)。零余额行保留供并发加锁 |
| F stock_event | type, happened_at, reason, reverses_id?, request_id | U(request_id)。入栏、转栏、拆分、合并、调整、冲销 |
| F stock_entry | event_id, line_no, batch_id, pen_id, delta, resulting_count | U(event_id,line_no)。同一事件的来源和去向形成批次血缘 |
| F batch_location | batch_id, pen_id, from_at, to_at?, event_id | 每个批次与栏位最多一个未结束区间。历史区间禁止重叠，通过锁定余额行后检查 |
| F animal / animal_assignment（P1） | ear_tag, status / animal_id, batch_id, pen_id, from_at, to_at? | 个体同一时刻最多一个归属。迁移关联 stock_event，不再次累加批次余额 |

**转栏事务**。锁批次，按 (batch_id,pen_id) 固定顺序创建缺失零余额行并锁定。比较客户端版本、源余额和目标状态，校验转移类流水总和为零。写事件、分录、余额、时段和受影响任务的暂停标记后一起提交。不得用单行 CHECK 代替跨行守恒检查。盘点差异单列事件。迟到流水不得覆盖后续事实，先生成更正请求并核对受影响的批次和任务。

**V63 位置区间**。stock_interval 视图按场、批次、栏位分区，以当前分录的生效时间为起点，下一分录的生效时间为终点。batch_location 在窗口计算后过滤零余额，保留清栏时间作为上一段的终点。每段头数直接读取 resulting_count。归档保留分录。应用写入持有场行锁，同场时间相同时新事件顺延一微秒，时钟倒退拒绝写入。升级前检测同一位置时间重复及相邻分录余额不连续，发现歧义停止迁移，先查明原始流水顺序和差异。

## 4. 巡检、病例与处置（B03–B08）

```mermaid
erDiagram
    INSPECTION_PLAN ||--o{ INSPECTION_TASK : schedules
    INSPECTION_TASK ||--o| INSPECTION_RECORD : completes
    INSPECTION_RECORD o|--o{ INCIDENT : reports
    HERD_BATCH ||--o{ INCIDENT : concerns
    INCIDENT ||--o{ INCIDENT_EVENT : records
    INCIDENT ||--o{ CASE_INCIDENT : assigned
    CLINICAL_CASE ||--|{ CASE_INCIDENT : includes
    CLINICAL_CASE ||--|{ CASE_ROUND : tracks
    CASE_ROUND ||--o{ CARE_PLAN : revises
    CARE_PLAN ||--o{ CARE_TASK : dispatches
    CARE_TASK ||--o{ EXECUTION_RECORD : receives
    CASE_ROUND ||--o{ FOLLOW_UP : reviews
```

所有表均为 F 表。事发位置使用独立的 batch_id、house_id、pen_id 和名称快照，流转后的新位置不修改旧记录。人员字段指向本场 membership，另存操作时的账号和显示名快照。

| 表 | 关键字段 | 关键约束 |
| --- | --- | --- |
| inspection_plan / inspection_plan_version | code, current_version_id?, status / plan_id, revision, cadence, timezone, checklist, deadline_rule | 同计划版本唯一，计划暂停不删除历史。inspection_target 保存每版对象与执行人 |
| inspection_task | plan_version_id, target_id, slot_start, due_at, assignee_id, status | U(plan_version_id,target_id,slot_start)，改版时核对旧版已生成时段 |
| inspection_record / inspection_correction | task_id, observed_at, observed_count, outcome, answers / record_id, reason, changes | U(task_id)，更正追加。异常结果与至少一条异常同事务提交 |
| incident | record_id?, batch_id, house_id, pen_id, occurred_at, received_at, affected_count?, count_unknown, priority, description, reporter_id, status, assigned_vet_id?, first_accepted_at?, duplicate_of_id? | 临时上报允许空 record_id。未知数量须为空，已知为正。禁止自指及循环判重 |
| incident_event / duty_slot | incident_id, type, actor_id, at, note? / vet_id, house_id, starts_at, ends_at | 首次接手时刻只写一次。候选范围取值班区与有效授权交集 |
| clinical_case / case_incident | case_no, owner_vet_id, status, current_round_id? / case_id, incident_id, linked_at, ended_at? | U(case_no)。每条异常只有一个未结束归属。重开沿用病例号 |
| case_round / case_note | case_id, round_no, opened_at, closed_at?, conclusion? / round_id, kind, author_id, body, supersedes_id? | U(case_id,round_no)。至多一个开放轮次。意见、确认、更正分开 |
| consultation | case_id, invited_vet_id, purpose, expires_at, revoked_at? | 限定病例，不能解锁其他批次、关联会话和签发动作 |
| consultation_grant | consultation_id, grant_id | V68 联合主键，追加记录发出邀请时的合格任职。active_consultation 按原任职编号、本场和账号复核 |
| care_plan | case_id, round_id, revision, incident_id, target_pen_id?, target_snapshot?, location_version, status, signed_by?, signed_at?, change_reason?, follow_up_due_at? | U(case_id,revision)。每病例最多一个现行版，暂停仍占现行位置 |
| care_task | plan_id, line_no, batch_id, pen_id, location_version, assignee_id?, due_at, status, requirements, block_reason? | U(plan_id,line_no)。生成任务锁定对象位置版本。接收人为空时必须有派发队列 |
| execution_record | task_id, request_id, occurred_at, actor_id, result, completed_items, quantity?, unit?, verification_status | U(request_id)。旧版补传标为待核实，不累计当前已执行量 |
| follow_up | round_id, plan_id, reviewer_id, decision, findings, next_due_at? | 区分移动端反馈、继续跟进和正式结案。只有责任兽医能关闭轮次 |
| prescription_event / prescription_lot（V69 批号） | prescription_id, action / prescription_id, medicine_revision_id, lot_no | 批号同时引用实际执行事件和处方药品行，三列联合主键，按药品版本和批号索引。禁止覆盖或删除，沿处方校验场与岗位权限。 |
| prescription / prescription_line / prescription_review（P1） | case_id, revision, author_id, status, valid_until / prescription_id, medicine_revision_id, requirements / prescription_id, reviewer_id, decision, reason | 每版独立记录。审核人不得与提交人同账号。受审版本锁定，专属任务引用已通过版本 |
| prevention_plan / prevention_target（P1） | revision, owner_vet_id, window_start, window_end, status / plan_id, batch_id, pen_id, target_count, assignee_id | 同版同对象唯一。prevention_execution 保存实际结果与漏执行原因，涉及用药时引用已通过的处方 |

V44 的 plan_positions 从来源异常的批次、栏位和发生时间出发，沿同一转栏事件的负向和正向 stock_entry 按时间递增查找候选位置。仅返回责任兽医有权查看且仍有存栏的结果。care_plan 以场号和栏位复合外键绑定目标，触发器禁止覆盖位置、来源及版本。care_task_scope、位置变更暂停和执行派发均使用方案目标。历史数据无单独目标时使用事件原栏。

同场之外还要保证同一父链。例子为 care_plan 的 (farm_id,case_id,round_id) 引用 case_round 的 (farm_id,case_id,id)。current_round_id 等回指先空后填，同事务完成，使用复合外键防止串案。判重时锁同场关联链，统一指向最终原件，发生并发变化时重新读取。多舍病例以授权覆盖全部关联对象为接手前提，否则拆分办理。

### 核心并发约束示例

```sql
CREATE UNIQUE INDEX uq_case_incident_open
    ON app.case_incident (farm_id, incident_id) WHERE ended_at IS NULL;
CREATE UNIQUE INDEX uq_case_round_open
    ON app.case_round (farm_id, case_id) WHERE closed_at IS NULL;
CREATE UNIQUE INDEX uq_care_plan_current
    ON app.care_plan (farm_id, case_id) WHERE status IN ('ACTIVE', 'PAUSED');
CREATE INDEX ix_incident_queue
    ON app.incident (farm_id, house_id, priority DESC, received_at, id)
    WHERE status IN ('UNASSIGNED', 'WAITING');
```

priority 使用有序 smallint。接手前在同事务核验有效授权与指定人，随后仅对 WAITING、版本相符且未被他人指定的记录更新，SET first_accepted_at = COALESCE(first_accepted_at, now())。失败方重新加载授权后的当前状态。换版和执行均按病例、方案、任务顺序锁定，检查剩余事项和位置版本。换版先将旧版置为 SUPERSEDED，再启用新版，失败整体回滚。结案与创建新任务共用病例行锁。

## 5. 知识、检索和医药目录（B09）

```mermaid
erDiagram
    ACCESS_SPACE ||--o{ KNOWLEDGE_BASE : owns
    KNOWLEDGE_BASE ||--o{ KNOWLEDGE_SOURCE : contains
    KNOWLEDGE_SOURCE ||--o{ DOCUMENT_REVISION : versions
    DOCUMENT_REVISION ||--o{ INDEX_JOB : processes
    DOCUMENT_REVISION ||--o{ DOCUMENT_REVIEW : reviewed
    DOCUMENT_REVISION ||--o{ KNOWLEDGE_CHUNK : produces
    DOCUMENT_REVISION ||--o{ INDEX_BUILD : builds
    INDEX_BUILD ||--o{ CHUNK_EMBEDDING : contains
    KNOWLEDGE_CHUNK ||--o{ CHUNK_EMBEDDING : represented
    KNOWLEDGE_SOURCE ||--o| ACTIVE_PUBLICATION : selects
    INDEX_BUILD ||--o| ACTIVE_PUBLICATION : serves
    AI_MESSAGE ||--o{ MESSAGE_CITATION : supports
    KNOWLEDGE_CHUNK ||--o{ MESSAGE_CITATION : locates
```

以下为 S 表，跨表引用同时带空间标识。公共文档的提交者和复核人使用 account_id 并核实其资格来源，不能要求平台管理员具有猪场成员身份。

| 表 | 字段 | 约束与用途 |
| --- | --- | --- |
| knowledge_base | code, title, audience, status, policy_version | U(code)。可见范围用 base_role 绑定准入角色。私有库不能通过改 space_id 公开 |
| knowledge_source | base_id, source_key, title, visibility_epoch | U(base_id,source_key)。来源是切换发布指针时的锁对象 |
| document_revision | source_id, revision, original_file_id, content_digest, extraction_profile, manifest_file_id?, report_digest?, submitted_by, status | U(source_id,revision)。同源同输入和配置复用处理产物。审核后正文、报告或范围变化必须产生新版本 |
| index_job | revision_id, stage, attempt, state, lease_until?, worker_id?, next_run_at, error_code?, input_digest | U(revision_id,stage,input_digest,attempt)，相同输入至多一个活动尝试 |
| review_assignment / document_review | revision_id, reviewer_account_id, qualification_id, expires_at, revoked_at? / assignment_id, report_digest, manifest_digest, decision, reason, decided_at | 每个分配单只提交一次决定。复核人与提交账号不同，签署时校验任务有效期 |
| knowledge_chunk | revision_id, upstream_chunk_id, ordinal, kind, heading_path, body, embedding_input, input_digest, source_ranges, estimated_tokens | U(revision_id,ordinal)。坐标保留有序数组。正文与向量化输入分开 |
| index_build | source_id, revision_id, generation, profile_id, status, expected_count, validated_at?, manifest_digest | U(source_id,generation)。重算向量可产生独立构建代次，不能覆盖历史向量 |
| chunk_embedding | build_id, revision_id, chunk_id, profile_id, embedding vector, input_digest | U(build_id,chunk_id)。构建与分块必须同版，向量维度、度量和模型配置一致 |
| active_publication | source_id, revision_id, build_id, published_at, published_by | U(source_id)，无行表示不可用于新检索。复合外键绑定同源、同版且同一空间的构建 |
| publication_event | source_id, old_build_id?, new_build_id?, action, reason, actor_id, at | 记录切换、撤回及回退。撤回的历史版本不能仅凭旧引用恢复 |
| catalog_category / catalog_entry / catalog_revision | kind, code / kind, code, category_id / entry_id, revision, title, fields, status | 公共空间区分疾病和兽药。目录每版经复核后展示，catalog_evidence 绑定资料版本与原文位置 |

**向量物理设计**。P0 先采用受限候选集的精确余弦距离计算。embedding_profile 保存不可变 provider、model_revision、dimensions、normalization、metric 与输入处理版本，入库校验非零、有限、维数一致。跨表维数由写入服务和数据库触发器同时检查。索引优先覆盖 (space_id,build_id,chunk_id)。只有压测证实必要时，按固定配置拆分分区或针对特定维度建立表达式 HNSW 索引。查询表达式和距离算子必须匹配。不同配置结果按排名融合，禁止直接比较原始距离。换模型并行构建、验收后逐源切换，旧构建留到回退窗口结束。

## 6. AI 会话与证据（B10）

| 表 | 字段与约束 |
| --- | --- |
| G model_endpoint / model_profile | endpoint 保存提供方、受控地址、secret_ref、启用状态。profile 保存版本、用途、模型名、允许数据级别、输入上限、超时与回退配置。密钥存外部凭据系统 |
| G embedding_profile | 关联不可变 model_profile，维度、度量与预处理变动必须新建配置。禁止原地改写已引用配置 |
| F ai_conversation | owner_account_id, title, status, created_at。按场和账号筛选，个人会话不能通过病例授权直接打开 |
| F ai_message | conversation_id, sequence_no, role, body, status, reply_to_id?, request_id。U(conversation_id,sequence_no)。中断结果单独标记 |
| F answer_run | message_id, requested_by, status, prompt_version, model_profile_id, auth_epoch, started_at, finished_at?, trace_id。重试生成新回答并保留上轮 |
| F message_citation | message_id, evidence_no, evidence_space_id, revision_id, build_id, chunk_id, quote_snapshot, locator, content_digest, rank。U(message_id,evidence_no) |
| F business_evidence | message_id, evidence_no, query_kind, parameters_digest, as_of, scope_digest, result_snapshot, object_refs。用于回查授权业务事实，不能当作通用 SQL 参数 |
| F case_adoption | case_note_id, message_id, selected_evidence, confirmed_by, confirmed_at, edited_text。与本人、同场、有效且完整的回答关联。正式记录与个人聊天分开保管 |
| S model_call | run_ref?, job_ref?, profile_id, purpose, attempt, duration_ms, input_tokens?, output_tokens?, outcome, trace_id。只留成本和错误类别 |
| S evaluation_set / evaluation_sample / evaluation_run（P1） | 固定合成样本、可接受来源与定位、预期拒答、检索配置、有效版本清单及逐题观测结果 |

引用存在两条归属链。消息侧用 (farm_id,message_id)，证据侧用 (evidence_space_id,revision_id,chunk_id) 及同版 build 的复合外键。触发器检查证据空间为公共或本场，应用再检查角色与文档有效性。跨类型引用编号使用不同前缀 K 和 D。不能因引用已保存就绕过撤权。不可见时隐藏依赖该证据的文字，无法逐段分离时隐藏整条回答。

## 7. 文件、待办、审计与可靠性

| 表 | 作用与关键约束 |
| --- | --- |
| S stored_file | object_key 全局唯一，digest, size_bytes, media_type, state, owner_account_id, retention_until?。附件分别用 incident_file、case_file、execution_file 等强类型关联，检查所属场 |
| S work_item / notification | 工作对象类型、对象编号、轮次、个人接收人或队列、期限、状态。收件人和队列恰选其一。通知按事件、轮次、接收人和渠道去重。已读时间独立保存 |
| S audit_event | actor_account_id, member_id?, action, target_type, target_id, before_state?, after_state?, reason_code?, outcome, occurred_at, trace_id。追加写，拒绝事件用独立事务记录脱敏事实 |
| S request_receipt | actor_id, operation, key, payload_digest, status, resource_id?, response_version?, expires_at。U(actor_id,operation,key)，绑定路由对象与正文摘要，禁止缓存完整私有响应 |
| F mobile_submission | actor_id, client_event_id, operation, payload_digest, resource_id, accepted_at。U(actor_id,client_event_id)。同一次现场操作跨设备重试时保留事件号，异文拒绝 |
| S outbox_event / consumer_receipt | event_id, aggregate_type, aggregate_id, aggregate_version, kind, payload_ref, available_at, attempt, lease_until?, state / consumer, event_id。全局 U(consumer,event_id) |
| S export_job（P1） | requested_by, filter_snapshot, authorization_version, file_id?, status, expires_at。生成和下载再次授权 |
| S delivery_attempt（P1） | notification_id, channel, attempt, outcome, next_run_at?。保留失败历史，退订后停止新投递 |

通用对象引用仅供待办、审计和事件定位，不能直接授权或代替领域外键。消费者按白名单分派并重读业务对象。幂等回执和写操作在同一事务提交，响应丢失可查回执。弱网补传另有长期唯一的客户端事件号，回执清理后仍由业务唯一键兜底。作业领取可使用 [FOR UPDATE SKIP LOCKED](https://www.postgresql.org/docs/17/sql-select.html)，仅用于多消费者队列，不能用于统计或余额核对。

## 8. 索引、访问控制与迁移

| 查询 | 首选索引或执行策略 |
| --- | --- |
| 选择猪场与授权 | membership(account_id,status,farm_id)，role_grant(farm_id,membership_id,role_id) 限未撤销记录，grant_area 复合唯一键 |
| 现场待办 | work_item(space_id,assignee_id,due_at,id) 限未结束项，队列接收人另建索引。逾期以查询时刻比较，禁止把当前时间固化在谓词 |
| 病例追踪 | clinical_case(farm_id,owner_vet_id,status,updated_at DESC,id)，incident_event(farm_id,incident_id,at,id) |
| 统计和对账 | inspection_task(farm_id,due_at,status)，stock_entry(farm_id,batch_id,pen_id,event_id)，审计按空间与时刻倒序 |
| 任务领取 | index_job(state,next_run_at,id)，outbox_event(state,available_at,id)，租约恢复另按 lease_until 扫描 |
| 检索和回看 | active_publication 唯一键、knowledge_chunk 版本序号键、message_citation(evidence_space_id,revision_id,message_id)、ai_conversation(farm_id,owner_account_id,updated_at DESC,id) |

为高频外键反向查找补索引，避免重复已有唯一索引。用脱敏样本和 EXPLAIN (ANALYZE, BUFFERS) 检查热点 SELECT，记录数据规模、命中率、排序和执行时间。写入热点先测量再决定分区。

**纵深隔离**。业务代码始终带作用域谓词。F 表启用并强制 RLS，运行账号不是所有者且无 BYPASSRLS。每个事务在连接上以事务局部设置传入已核验的 farm_id 和 actor_id，缺失或空值默认无行。USING 和 WITH CHECK 同时限制读写。S 表仅放行当前空间，访问公共已发布资料和指定复核版本通过受限查询入口。场选择、启动邀请、授权装载和跨场调度使用最小投影专用入口，不能给普通请求开放跨场直查。连接归还前结束事务，测试同一连接切场和失败回滚。参见 [PostgreSQL 行安全](https://www.postgresql.org/docs/17/ddl-rowsecurity.html)。

**迁移计划**。保留 V1。以下是迁移组而非预占版本号。实施时按仓库最新编号递增。第一组先实现角色的区域类型与空范围，第三组建舍栏后补 grant_area 和 invitation_area 的实体外键，未就绪区域不放权。

1. 基础 schema、账号、场、授权、审计、文件、回执、事件和站内待办。先验证空库、首任、双场隔离、末任竞争和撤权。
2. 模型配置、知识来源、审核、分块、构建、发布、目录、会话与引用。验证重启恢复、失败回退和跨域引用拒绝。
3. 场舍、批次、计划、异常、病例、执行、复查，补入业务证据和病例采纳。验证守恒、并发抢单、跨场复合外键、换版与断网重试。
4. P1 逐能力增加处方、防疫、个体、评估、导出和外部投递。P2 不预建空表。

对已有库先扩展、分批回填、核对数量与孤儿行、校验约束，再切换读取。收缩字段另发版本。失败优先回退应用或发布指针，数据修复使用新迁移。恢复演练必须配套对象版本与密钥引用。新 schema 不继承现有 public 只读账号的默认授权，调试权限按需另授，禁止向诊断工具开放原始会话或凭据表。

## V73 个人中心与邮箱验证码

| 表 | 关键字段 | 约束 |
| --- | --- | --- |
| user_profile | account_id, display_name, real_name, phone, email, email_verified_at, bio, avatar_png, row_version, updated_at | 一账号一档；已验证邮箱唯一，头像最多 256 KiB，乐观锁 |
| user_email_challenge | account_id, session_id, target_email, code_digest, expires_at, attempts, window_started_at, sent_count, last_sent_at | 一账号一挑战；验证码仅保存 HMAC 摘要，绑定会话与目标，过期或使用后清空 |
| email_code_quota | target_digest, window_started_at, sent_count, last_sent_at | 按收件地址摘要限制发送频率，与账号限流共同生效 |

三表全部字段均包含简明中文 SQL 注释；不回填或清除旧账号业务数据。
