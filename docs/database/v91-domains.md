# V91 数据库领域地图

以迁移后 PostgreSQL 目录为准。111 张业务表、264 条外键，另有 Flyway 自身的历史表。应用仍使用同一套 public 表，分组仅用于阅读。参见[触发器职责](v91-triggers.md)、[保留扩展记录的理由](../engineering/decisions/0002-database-boundaries.md)和[原始审查](v88-schema-audit.md)。

## 升级和回退

1. 停止所有旧写入端和后台任务。备份数据库，先在恢复副本运行新包并验证 Flyway。检查库外只读报表是否引用 pending_invitations、vet_assignment 或四个旧审计辅助函数。兽医查询改用 eligible_role_grant 并限制 VET。
2. V89 保留 one_pending_invitation 唯一索引。V90 对方案头加排他锁，等待锁超过 5 秒或发现缺失、不一致的首步就中止该次迁移。先核对原记录和已成功的迁移版本，禁止强制补值或跳过校验。
3. V90 后按 farm_id、plan_id 和 ordinal=1 关联首步读取 content、feedback_required、worker_id、due_at。先写头再写步骤，同一事务提交。新审计从步骤查负责人和期限，旧快照不重写。V91 精简审计函数，历史记录不变。
4. 在隔离副本执行 [只读检查](../../scripts/check-schema-v91.sql)，核对历史方案、签发、交接可见性、管理员授权和会话撤销。确认后才安排目标库维护窗口，同步升级后端，禁止混用旧实例。开放写入前失败可还原完整备份并切回匹配的旧包。若已产生新写入，先停写、保留增量并对账，不得直接覆盖。
5. 升级演练使用虚构数据。对每张表按行 JSON 算摘要并排序，保留重复项和行数。方案头用首步还原旧字段再比较。摘要用于发现意外变化，不代替备份恢复演练。

## 导航

- [D01 账号与组织](#d01) · 12 张
- [D02 猪群与场舍](#d02) · 13 张
- [D03 巡检与异常](#d03) · 14 张
- [D04 病例与处置](#d04) · 16 张
- [D05 防疫](#d05) · 6 张
- [D06 药品与处方](#d06) · 10 张
- [D07 知识与目录](#d07) · 19 张
- [D08 问答与检索](#d08) · 10 张
- [D09 待办审计与报表](#d09) · 11 张

图只画域内外键，表格列全跨域引用。父表在左，虚线表示引用，圆圈表示可选，分叉表示多行。基数按列是否允许空值和完整主键、唯一约束计算，部分索引及状态规则可能进一步收紧。复合键列按声明顺序配对。无域内连线的表仍列在表格中。

<a id="d01"></a>

## D01 账号与组织

```mermaid
erDiagram
    account ||..o{ admin_grant : "account_id → id"
    account |o..o{ admin_grant : "granted_by → id"
    account |o..o{ admin_grant : "revoked_by → id"
    identity_binding |o..o{ device_session : "account_id, binding_id → account_id, id"
    account ||..o{ device_session : "account_id → id"
    farm |o..o{ device_session : "active_space_id → id"
    account ||..o{ identity_binding : "account_id → id"
    account ||..o| user_profile : "account_id → id"
    account ||..o| user_email_challenge : "account_id → id"
    account ||..o{ membership : "account_id → id"
    farm ||..o{ membership : "farm_id → id"
    membership ||..o{ role_grant : "farm_id, membership_id → farm_id, id"
    account ||..o{ role_grant : "granted_by → id"
    farm ||..o{ invitation : "farm_id → id"
    account ||..o{ invitation : "issued_by → id"
    account ||..o{ invitation : "target → id"
    farm ||..o{ manager_handover : "farm_id → id"
    account ||..o{ manager_handover : "incoming → id"
    account ||..o{ manager_handover : "initiated_by → id"
    account ||..o{ manager_handover : "outgoing → id"
```

| 表 | 主键 | 职责 | 跨域外键 |
| --- | --- | --- | --- |
| `account` | `id` | 登录主体，停用账号不能删除历史归属。 | — |
| `admin_grant` | `id` | 授权区间可多次发生，不能只留账号布尔值。核对当前标志是否与未撤销授权一致。 | — |
| `device_session` | `id` | 多设备、撤销和切场版本独立。 | — |
| `identity_binding` | `id` | 外部身份可解绑重绑，不能并成账号上的单个微信字段。 | — |
| `user_profile` | `account_id` | 头像、联系方式、验证状态分离，避免登录路径加载大字段和个人信息。 | — |
| `user_email_challenge` | `account_id` | 账号维度的短期验证挑战，不能与长期资料一起读取。 | — |
| `email_code_quota` | `target_digest` | 收件目标限频与账号挑战键不同，同一目标可跨账号请求。 | — |
| `farm` | `id` | 猪场是业务隔离根。 | — |
| `membership` | `id` | 账号在猪场的成员身份与授权范围不同。 | — |
| `role_grant` | `id` | 同一成员可多角色、多区域、多时段。 | `farm_id, house_id` → `house(farm_id, id)`<br>`farm_id, pen_id` → `pen(farm_id, id)` |
| `invitation` | `id` | 邀请可过期、拒绝，未接受时没有正式成员关系。 | — |
| `manager_handover` | `id` | 管理权交接有独立流程，不同于兽医交接日志。 | — |

<a id="d02"></a>

## D02 猪群与场舍

```mermaid
erDiagram
    house ||..o{ pen : "farm_id, house_id → farm_id, id"
    herd_batch ||..o{ batch_balance : "farm_id, batch_id → farm_id, id"
    pen ||..o{ batch_balance : "farm_id, pen_id → farm_id, id"
    stock_event |o..o{ stock_event : "farm_id, corrects_id → farm_id, id"
    batch_balance ||..o{ stock_entry : "farm_id, batch_id, pen_id → farm_id, batch_id, pen_id"
    stock_event ||..o{ stock_entry : "farm_id, event_id → farm_id, id"
    stock_event ||..o{ stock_review : "farm_id, event_id → farm_id, id"
    animal ||..o{ animal_assignment : "farm_id, animal_id → farm_id, id"
    batch_balance ||..o{ animal_assignment : "farm_id, batch_id, pen_id → farm_id, batch_id, pen_id"
    stock_event |o..o{ animal_assignment : "farm_id, inbound_id → farm_id, id"
    stock_event |o..o{ animal_assignment : "farm_id, outbound_id → farm_id, id"
    animal_assignment ||..o{ animal_case : "farm_id, animal_id, assignment_id → farm_id, animal_id, id"
    animal_assignment ||..o{ animal_weight : "farm_id, animal_id, assignment_id → farm_id, animal_id, id"
    pen ||..o{ farm_sensor : "farm_id, pen_id → farm_id, id"
    farm_sensor ||..o{ sensor_sample : "farm_id, sensor_id → farm_id, id"
```

| 表 | 主键 | 职责 | 跨域外键 |
| --- | --- | --- | --- |
| `house` | `id` | 场舍是授权范围，下面可有多个栏位。 | `farm_id` → `farm(id)` |
| `pen` | `id` | 栏位可独立停用，是存栏和现场任务的定位键。 | — |
| `herd_batch` | `id` | 同一批次可分多栏。 | `farm_id` → `farm(id)` |
| `batch_balance` | `farm_id, batch_id, pen_id` | 当前数量和并发版本，不能用无锁历史汇总代替。 | — |
| `stock_event` | `id` | 一次业务操作统一记录原因、时间和更正关系。 | `actor` → `account(id)`<br>`farm_id` → `farm(id)` |
| `stock_entry` | `farm_id, event_id, batch_id, pen_id` | 调栏等单次操作有多条出入明细。 | — |
| `stock_review` | `id` | 历史更正对下游业务的核查流程。 | `farm_id` → `farm(id)`<br>`requested_by` → `account(id)`<br>`resolved_by` → `account(id)` |
| `animal` | `id` | 个体与耳标生命周期独立于栏位。 | `farm_id` → `farm(id)` |
| `animal_assignment` | `id` | 在栏区间和进出来源，转栏不能覆盖历史。 | — |
| `animal_case` | `id` | 个体与病例关联，不能按当前栏位推测历史病例。 | `farm_id, case_id, incident_id` → `case_incident(farm_id, case_id, incident_id)`<br>`linked_by` → `account(id)` |
| `animal_weight` | `id` | 同一个体有多次称重，关联当时在栏记录。 | `actor` → `account(id)` |
| `farm_sensor` | `id` | 手工导入的测点档案；无硬件不等于无需导入来源。 | — |
| `sensor_sample` | `id` | 同一测点多次采样；若明确取消手工导入再连同测点一起评估下线。 | `actor` → `account(id)` |

<a id="d03"></a>

## D03 巡检与异常

```mermaid
erDiagram
    inspection_plan |o..o| inspection_plan : "farm_id, previous_id → farm_id, id"
    inspection_plan |o..o{ inspection_plan : "farm_id, series_id → farm_id, id"
    inspection_plan ||..o{ inspection_task : "farm_id, plan_id → farm_id, id"
    inspection_task ||..o| inspection_record : "farm_id, task_id → farm_id, id"
    inspection_record ||..o{ inspection_correction : "farm_id, record_id → farm_id, id"
    incident |o..o{ incident : "farm_id, duplicate_of_id → farm_id, id"
    inspection_record |o..o{ incident : "farm_id, record_id → farm_id, id"
    incident ||..o{ incident_event : "farm_id, incident_id → farm_id, id"
    incident ||..o{ incident_supplement : "farm_id, incident_id → farm_id, id"
    incident |o..o{ health_file : "farm_id, incident_id → farm_id, id"
    incident_supplement |o..o{ health_file : "farm_id, incident_id, supplement_id → farm_id, incident_id, id"
```

| 表 | 主键 | 职责 | 跨域外键 |
| --- | --- | --- | --- |
| `inspection_plan` | `id` | 计划可派生多次巡检及版本。 | `farm_id, batch_id, pen_id` → `batch_balance(farm_id, batch_id, pen_id)`<br>`farm_id` → `farm(id)`<br>`farm_id, member_id` → `membership(farm_id, id)`<br>`revised_by` → `account(id)` |
| `inspection_task` | `id` | 任务可能未执行、改派或取消。 | — |
| `inspection_record` | `id` | 每任务最多一份结果，现场事实与可变派工状态分开。 | `author` → `account(id)` |
| `inspection_correction` | `id` | 原始巡检记录不覆盖，更正可单独追溯。 | `author` → `account(id)` |
| `incident` | `id` | 临时上报不一定有巡检，巡检也可有多条异常。 | `farm_id, batch_id, pen_id` → `batch_balance(farm_id, batch_id, pen_id)`<br>`farm_id, house_id` → `house(farm_id, id)`<br>`reporter` → `account(id)` |
| `incident_event` | `id` | 接诊、转交、分流等时间线事件。 | `actor_id` → `account(id)` |
| `incident_supplement` | `id` | 补充说明有独立作者和附件，不是每个事件都附带证据。 | `author` → `account(id)` |
| `health_file` | `id` | 附件可先于业务提交，按关联对象授权。 | `farm_id, execution_record_id` → `execution_record(farm_id, id)`<br>`farm_id` → `farm(id)`<br>`owner_id` → `account(id)` |
| `evidence_retirement` | `file_id` | 附件撤回后要识别旧回执并清理存储对象。 | `farm_id` → `farm(id)` |
| `health_submission` | `farm_id, actor, client_event_id` | 跨请求的客户端事件去重，与请求幂等键的作用域不同。 | `actor` → `account(id)`<br>`farm_id` → `farm(id)` |
| `vet_shift` | `id` | 值班排期不等于长期兽医资格。 | `farm_id, member_id` → `membership(farm_id, id)` |
| `triage_conflict` | `work_id, candidate` | 并发接诊的原候选人和版本，不能只查当前负责人。 | `candidate` → `account(id)`<br>`work_id` → `work_item(id)` |
| `health_signal_rule` | `farm_id` | 每场可选阈值和独立版本；与猪场主档配置变更权限不同。 | `farm_id` → `farm(id)` |
| `health_signal` | `id` | 一条规则可产生多次预警、定位和转办。 | `farm_id, case_id` → `clinical_case(farm_id, id)`<br>`farm_id` → `farm(id)`<br>`farm_id, house_id` → `house(farm_id, id)`<br>`farm_id, pen_id` → `pen(farm_id, id)` |

<a id="d04"></a>

## D04 病例与处置

```mermaid
erDiagram
    case_round |o..o| clinical_case : "farm_id, id, current_round_id → farm_id, case_id, id"
    clinical_case ||..o{ case_round : "farm_id, case_id → farm_id, id"
    clinical_case ||..o{ case_incident : "farm_id, case_id → farm_id, id"
    consultation |o..o{ case_note : "farm_id, case_id, author_id, consultation_id → farm_id, case_id, invited_vet_id, id"
    case_round ||..o{ case_note : "farm_id, case_id, round_id → farm_id, case_id, id"
    case_round ||..o{ case_follow_up : "farm_id, case_id, round_id → farm_id, case_id, id"
    clinical_case ||..o{ case_handover : "farm_id, case_id → farm_id, id"
    case_note |o..o{ case_disease_assessment : "farm_id, case_id, round_id, confirmation_note_id → farm_id, case_id, round_id, id"
    case_round ||..o{ case_disease_assessment : "farm_id, case_id, round_id → farm_id, case_id, id"
    clinical_case ||..o{ consultation : "farm_id, case_id → farm_id, id"
    consultation ||..o{ consultation_grant : "consultation_id → id"
    case_incident ||..o{ care_plan : "farm_id, case_id, incident_id → farm_id, case_id, incident_id"
    case_note ||..o{ care_plan : "farm_id, case_id, round_id, confirmation_id → farm_id, case_id, round_id, id"
    care_plan ||..o{ plan_step : "farm_id, plan_id → farm_id, id"
    care_plan ||..o{ execution_task : "farm_id, plan_id → farm_id, id"
    plan_step ||..o| execution_task : "farm_id, plan_id, ordinal → farm_id, plan_id, ordinal"
    execution_task ||..o{ execution_record : "farm_id, task_id → farm_id, id"
    execution_record ||..o| execution_verification : "farm_id, record_id → farm_id, id"
    case_note ||..o| case_adoption : "farm_id, case_id, round_id, note_id → farm_id, case_id, round_id, id"
    case_adoption ||..o| adoption_warning : "adoption_id → id"
```

| 表 | 主键 | 职责 | 跨域外键 |
| --- | --- | --- | --- |
| `clinical_case` | `id` | 稳定病例编号和当前责任人，重开时仍沿用。 | `farm_id` → `farm(id)`<br>`owner_vet_id` → `account(id)` |
| `case_round` | `id` | 每轮开结案信息及复查上下文。 | — |
| `case_incident` | `farm_id, case_id, incident_id` | 一案多来源，保留解除关联时间。 | `farm_id, incident_id` → `incident(farm_id, id)` |
| `case_note` | `id` | 病程、专业确认、会诊意见共享记录结构，已有合理复用。 | `author_id` → `account(id)` |
| `case_follow_up` | `id` | 复查决定参与状态流转，不能降为自由文本。 | `author_id` → `account(id)` |
| `case_handover` | `id` | 交接时间参与专业确认有效性判定，不只是审计。 | `manager` → `account(id)`<br>`next_vet` → `account(id)`<br>`previous_vet` → `account(id)` |
| `case_disease_assessment` | `id` | 主要疾病归类需保留变更历史。 | `author_id` → `account(id)`<br>`catalog_revision_id` → `catalog_revision(id)` |
| `consultation` | `id` | 邀请及期限可单独撤销。 | `invited_vet_id` → `account(id)` |
| `consultation_grant` | `consultation_id, grant_id` | 会诊绑定原授权集合，撤权后新授权不能自动复活旧邀请。 | `grant_id` → `role_grant(id)` |
| `care_plan` | `id` | 方案头保存病例轮次、版本、签发和复查期限。 | `farm_id, target_pen_id` → `pen(farm_id, id)`<br>`signed_by` → `account(id)` |
| `plan_step` | `farm_id, plan_id, ordinal` | 每版支持多步骤，保留明细，去掉与方案头的重复维护。 | `worker_id` → `account(id)` |
| `execution_task` | `id` | 草稿阶段未派工，任务独立流转和改派。 | — |
| `execution_record` | `id` | 开始、部分完成、受阻等均可多次记录。 | `actor_id` → `account(id)` |
| `execution_verification` | `id` | 只有特定历史反馈需核实，独立核实人且禁止覆写原记录。 | `verified_by` → `account(id)` |
| `case_adoption` | `id` | 明确选择的依据和采纳人，独立不可改动。 | `confirmed_by` → `account(id)`<br>`message_id` → `business_evidence(message_id)` |
| `adoption_warning` | `adoption_id` | 两列一对一，但撤回提醒晚于不可变采纳记录产生。 | — |

<a id="d05"></a>

## D05 防疫

```mermaid
erDiagram
    prevention_plan ||..o{ prevention_target : "farm_id, plan_id → farm_id, id"
    prevention_target ||..o{ prevention_revision : "farm_id, target_id → farm_id, id"
    prevention_revision ||..o| prevention_assignment : "farm_id, target_id, revision → farm_id, target_id, revision"
    prevention_revision ||..o| prevention_execution : "farm_id, target_id, revision → farm_id, target_id, revision"
    prevention_plan ||..o{ prevention_handover : "farm_id, plan_id → farm_id, id"
```

| 表 | 主键 | 职责 | 跨域外键 |
| --- | --- | --- | --- |
| `prevention_plan` | `id` | 计划统管多个目标及负责人。 | `farm_id, batch_id` → `herd_batch(farm_id, id)`<br>`owner_vet_id` → `account(id)` |
| `prevention_target` | `id` | 当前可执行数量与状态按栏位区分。 | `assignee_id` → `account(id)`<br>`farm_id, pen_id` → `pen(farm_id, id)`<br>`farm_id, prescription_id` → `prescription(farm_id, id)` |
| `prevention_revision` | `id` | 调整时间窗、地点和剩余量时固化版本。 | `farm_id, prescription_id` → `prescription(farm_id, id)` |
| `prevention_assignment` | `id` | 每版最多一次派发，可派发未执行，派发人与执行人职责分离。 | `assignee_id` → `account(id)`<br>`dispatcher` → `account(id)` |
| `prevention_execution` | `id` | 每版最多一次执行，与历史版本绑定，避免重复累计。 | `actor` → `account(id)` |
| `prevention_handover` | `id` | 按计划版本追加，防疫详情按角色回读交接历史。 | `manager` → `account(id)`<br>`next_vet` → `account(id)`<br>`previous_vet` → `account(id)` |

<a id="d06"></a>

## D06 药品与处方

```mermaid
erDiagram
    prescription ||..o{ prescription_line : "farm_id, prescription_id → farm_id, id"
    prescription ||..o| prescription_review : "farm_id, prescription_id, author_id, reviewer_id → farm_id, id, author_id, reviewer_id"
    prescription ||..o{ prescription_event : "farm_id, prescription_id → farm_id, id"
    prescription_event ||..o{ prescription_lot : "prescription_id, action → prescription_id, action"
    prescription_line ||..o{ prescription_lot : "prescription_id, medicine_revision_id → prescription_id, medicine_revision_id"
    prescription_event ||..o{ prescription_stock_action : "farm_id, prescription_id, execution_event_id → farm_id, prescription_id, id"
    medicine_stock_lot ||..o{ medicine_stock_event : "farm_id, lot_id → farm_id, id"
    medicine_stock_event |o..o| medicine_stock_event : "farm_id, lot_id, reversed_event_id → farm_id, lot_id, id"
    prescription_stock_action |o..o{ medicine_stock_event : "farm_id, prescription_id, source_id → farm_id, prescription_id, id"
    medicine_stock_event ||..o| medicine_supply : "farm_id, lot_id, event_id → farm_id, lot_id, id"
    medicine_stock_event ||..o{ medicine_supply : "farm_id, lot_id, receipt_id → farm_id, lot_id, id"
```

| 表 | 主键 | 职责 | 跨域外键 |
| --- | --- | --- | --- |
| `prescription` | `id` | 处方头独立版本、有效期、签发及库存策略。 | `author_id` → `account(id)`<br>`farm_id, case_id, incident_id` → `case_incident(farm_id, case_id, incident_id)`<br>`farm_id, case_id, round_id, confirmation_id` → `case_note(farm_id, case_id, round_id, id)`<br>`farm_id, target_pen_id` → `pen(farm_id, id)`<br>`reviewer_id` → `account(id)`<br>`worker_id` → `account(id)` |
| `prescription_line` | `id` | 一张处方有多个药品要求。 | `medicine_revision_id` → `catalog_revision(id)` |
| `prescription_review` | `id` | 申请人与复核人分离，独立不可变结论。 | — |
| `prescription_event` | `id` | 签发、执行、暂停等事件链。 | `actor` → `account(id)` |
| `prescription_lot` | `prescription_id, medicine_revision_id, lot_no` | 记录实际包装批号；不能由库存流水补造旧执行证据。 | — |
| `prescription_stock_action` | `id` | 记录执行核算、历史未追踪和更正原因，可关联多条库存变动。 | `actor` → `account(id)` |
| `medicine_stock_lot` | `id` | 药品批次库存及并发版本。 | `farm_id` → `farm(id)`<br>`medicine_entry_id` → `catalog_entry(id)`<br>`medicine_entry_id, medicine_revision_id` → `catalog_revision(entry_id, id)` |
| `medicine_stock_event` | `id` | 药品增减、冲正及来源流水。 | `actor` → `account(id)` |
| `medicine_stock_threshold` | `id` | 按猪场、药品和单位配置，不是单批次属性。 | `farm_id` → `farm(id)`<br>`medicine_entry_id` → `catalog_entry(id)`<br>`updated_by` → `account(id)` |
| `medicine_supply` | `event_id` | 入库后可另行补登采购；退供要关联原收货，登记人可能与入库人不同。 | `actor` → `account(id)` |

<a id="d07"></a>

## D07 知识与目录

```mermaid
erDiagram
    knowledge_base |o..o{ knowledge_source : "scope_key, base_id → scope_key, id"
    knowledge_file |o..o{ document_revision : "scope_key, original_file_id → scope_key, id"
    knowledge_source |o..o{ document_revision : "scope_key, source_id → scope_key, id"
    index_job ||..o| document_artifact : "revision_id, job_id → revision_id, id"
    document_revision |o..o{ index_job : "scope_key, revision_id → scope_key, id"
    document_artifact ||..o{ knowledge_chunk : "revision_id → revision_id"
    index_build ||..o{ chunk_embedding : "revision_id, build_id → revision_id, id"
    knowledge_chunk ||..o{ chunk_embedding : "revision_id, chunk_id → revision_id, id"
    document_review ||..o{ index_build : "revision_id, review_id → revision_id, id"
    document_revision ||..o{ index_build : "source_id, revision_id → source_id, id"
    document_revision |o..o{ review_assignment : "scope_key, revision_id → scope_key, id"
    review_assignment ||..o| document_review : "revision_id, assignment_id → revision_id, id"
    index_build ||..o| active_publication : "source_id, revision_id, build_id → source_id, revision_id, id"
    index_build |o..o{ publication_event : "new_build_id → id"
    index_build |o..o{ publication_event : "old_build_id → id"
    document_revision ||..o{ publication_event : "source_id, revision_id → source_id, id"
    catalog_category ||..o{ catalog_revision : "kind, category_id → kind, id"
    catalog_entry ||..o{ catalog_revision : "kind, entry_id → kind, id"
    catalog_revision ||..o{ catalog_evidence : "catalog_id → id"
    index_build ||..o{ catalog_evidence : "revision_id, build_id → revision_id, id"
    knowledge_chunk ||..o{ catalog_evidence : "revision_id, chunk_id → revision_id, id"
    health_article_image |o..o{ health_article : "cover_image_id → id"
```

| 表 | 主键 | 职责 | 跨域外键 |
| --- | --- | --- | --- |
| `knowledge_base` | `id` | 可见性及知识库边界。 | `created_by` → `account(id)`<br>`farm_id` → `farm(id)` |
| `knowledge_source` | `id` | 来源稳定键和发布可见性，允许多次修订。 | `farm_id` → `farm(id)` |
| `knowledge_file` | `id` | 原件可先上传，权限、摘要与存储生命周期独立。 | `farm_id` → `farm(id)`<br>`owner_id` → `account(id)` |
| `document_revision` | `id` | 标题、主题、有效期及原件的版本化关联。 | `farm_id` → `farm(id)`<br>`submitted_by` → `account(id)` |
| `document_artifact` | `revision_id` | 解析大字段与具体成功任务关联，不应挂入高频版本列表。 | — |
| `index_job` | `id` | 多次尝试、租约、工作进度和失败恢复。 | `farm_id` → `farm(id)` |
| `knowledge_chunk` | `id` | 一份文档多个分块，定位引用证据。 | — |
| `chunk_embedding` | `build_id, chunk_id` | 分块与构建关联，同一内容可按模型重建。 | — |
| `index_build` | `id` | 发布前验证及模型维度，允许多代索引。 | `created_by` → `account(id)`<br>`embedding_profile_id` → `model_profile(id)` |
| `review_assignment` | `id` | 复核指派可过期、撤销、重派。 | `assigned_by` → `account(id)`<br>`farm_id` → `farm(id)`<br>`grant_id` → `role_grant(id)`<br>`reviewer_id` → `account(id)` |
| `document_review` | `id` | 每次指派至多一份结论，证据引用需保留。 | — |
| `active_publication` | `source_id` | 当前生效指针，避免每次检索重放全部发布事件。 | `published_by` → `account(id)` |
| `publication_event` | `id` | 发布、撤回和替换的不可逆历史。 | `actor_id` → `account(id)` |
| `catalog_category` | `id` | 目录按种类复用分类，行少不代表无独立标识。 | — |
| `catalog_entry` | `id` | 疾病或兽药的稳定编码。 | — |
| `catalog_revision` | `id` | 同一编码的多个版本，处方引用准确版本。 | `grant_id` → `role_grant(id)`<br>`reviewer_id` → `account(id)`<br>`submitted_by` → `account(id)` |
| `catalog_evidence` | `catalog_id, chunk_id` | 目录版本与知识证据的多对多关联。 | — |
| `health_article` | `id` | 编辑和发布状态独立于需复核的知识来源。 | `created_by` → `account(id)`<br>`updated_by` → `account(id)` |
| `health_article_image` | `id` | 文章图片有独立上传与内容鉴权，不应与临床附件混存授权。 | `uploaded_by` → `account(id)` |

<a id="d08"></a>

## D08 问答与检索

```mermaid
erDiagram
    model_profile ||..o{ model_call : "profile_id → id"
    ai_conversation ||..o{ ai_message : "conversation_id → id"
    ai_message |o..o{ ai_message : "conversation_id, reply_to → conversation_id, id"
    model_profile |o..o{ answer_run : "chat_id → id"
    ai_message ||..o| answer_run : "conversation_id, message_id → conversation_id, id"
    model_profile |o..o{ answer_run : "embedding_id → id"
    model_profile |o..o{ answer_run : "rerank_id → id"
    ai_message ||..o{ message_citation : "message_id → id"
    ai_message ||..o| business_evidence : "message_id → id"
    model_profile ||..o{ retrieval_experiment : "profile_id → id"
    retrieval_experiment ||..o{ citation_sample : "experiment_id → id"
```

| 表 | 主键 | 职责 | 跨域外键 |
| --- | --- | --- | --- |
| `model_profile` | `id` | 模型配置版本、用途及可见范围。 | `created_by` → `account(id)`<br>`farm_id` → `farm(id)` |
| `model_call` | `id` | 独立记录每次调用和费用，问答可包含多个调用。 | `farm_id` → `farm(id)` |
| `ai_conversation` | `id` | 多轮上下文和访问权限。 | `farm_id, case_id` → `clinical_case(farm_id, id)`<br>`farm_id` → `farm(id)`<br>`farm_id, house_id` → `house(farm_id, id)`<br>`owner_id` → `account(id)` |
| `ai_message` | `id` | 消息顺序、作者及内容。 | — |
| `answer_run` | `id` | 生成任务有状态、失败和反馈，不是每条消息都有。 | `session_id` → `device_session(id)` |
| `message_citation` | `message_id, key` | 一条消息可引用多个知识片段。 | `revision_id, build_id` → `index_build(revision_id, id)`<br>`revision_id, chunk_id` → `knowledge_chunk(revision_id, id)` |
| `business_evidence` | `message_id` | 只对涉及业务的回答保存时点与事实，受病例权限约束。 | `round_id` → `case_round(id)` |
| `retrieval_experiment` | `id` | 检索对照实验主记录。 | `actor` → `account(id)`<br>`farm_id` → `farm(id)` |
| `retrieval_probe` | `id` | 按索引构建记录探测问题和结果，不与实验抽检混作一类。 | `actor_id` → `account(id)`<br>`build_id` → `index_build(id)` |
| `citation_sample` | `id` | 引用抽检有独立评审，不等于所有引用本身。 | `actor` → `account(id)`<br>`chunk_id` → `knowledge_chunk(id)` |

<a id="d09"></a>

## D09 待办审计与报表

```mermaid
erDiagram
    work_item ||..o{ notification : "work_id → id"
    notification ||..o{ reminder_delivery : "notification_id → id"
    reminder_subscription ||..o{ reminder_delivery : "subscription_id → id"
    notification |o..o| wechat_once : "notification_id → id"
    report_permission |o..o{ report_export : "permission_id → id"
    report_export ||..o{ export_object : "export_id → id"
```

| 表 | 主键 | 职责 | 跨域外键 |
| --- | --- | --- | --- |
| `work_item` | `id` | 一件工作流转多次，可能归个人或队列。 | `assignee` → `account(id)`<br>`farm_id` → `farm(id)`<br>`farm_id, pen_id` → `pen(farm_id, id)` |
| `notification` | `id` | 多人接收同一工作事件，阅读状态各自独立。 | `recipient` → `account(id)` |
| `reminder_subscription` | `id` | 订阅同意、通道和撤回生命周期。 | `account_id` → `account(id)` |
| `reminder_delivery` | `id` | 外部发送状态及失败重试，不等于站内已读。 | — |
| `wechat_once` | `binding_id` | 一次授权与消费受微信绑定约束，不能推导为长期同意。 | `binding_id` → `identity_binding(id)`<br>`farm_id` → `farm(id)`<br>`session_id` → `device_session(id)` |
| `audit_event` | `id` | 操作结果包含失败和拒绝，可能没有行变化。 | `actor` → `account(id)`<br>`farm_id` → `farm(id)` |
| `audit_change` | `seq` | 一次操作可改变多行，按请求标识关联。 | `farm_id` → `farm(id)` |
| `command_receipt` | `actor, key` | 请求级幂等保护，不能只靠审计记录。 | `actor` → `account(id)`<br>`farm_id` → `farm(id)` |
| `report_permission` | `id` | 导出权限可撤销，影响后续下载。 | `grant_id` → `role_grant(id)`<br>`granted_by` → `account(id)` |
| `report_export` | `id` | 导出请求及权限快照，失败时可能没有文件。 | `actor` → `account(id)`<br>`farm_id` → `farm(id)` |
| `export_object` | `id` | 文件可有未发布对象，唯一限制只约束已发布对象。 | — |
