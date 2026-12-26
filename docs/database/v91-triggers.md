# V91 触发器与函数职责

按 PostgreSQL 目录核对 145 个用户触发器，绑定 35 个函数。以下数量按绑定计，同一函数可以服务多张表。另有 17 个普通函数。排查写入时先查源表的触发时点，再查下游表与事务，不能只搜索 Mapper。

- 审计只负责留痕。capture_change 的 64 个绑定复用 audit_entity_fields 和 audit_fields。V91 将多次重命名形成的四层中转函数移除。新增字段须显式允许，保留空对象、显式 JSON null 和会诊意见分支。trace_field_job 仍可单独使用通用投影。
- reject_audit_edit 的 38 个绑定保护追加历史，包含方案步骤。禁止更新和删除的边界与记录变更的边界不同。
- validate_plan_step 锁定草稿并校验截止时间。check_plan_steps 在事务结束时检查方案头，允许同一事务先建头再建首步。导入必须在一次事务内写完。
- 防疫版本、撤回提示和抢单候选依赖 snapshot_prevention、flag_withdrawn_adoptions、remember_triage_candidates。不要在服务层再插入相同历史。
- 涉及待办派发、失效、处方暂停等跨表动作，修改前核对触发条件、审计上下文和并发回归。外部通知发送仍由应用处理。

## 绑定明细

| 函数 | 数量 | 表与触发条件 |
| --- | ---: | --- |
| `cancel_read_reminder` | 1 | AFTER UPDATE OF read_at · notification |
| `capture_change` | 64 | AFTER INSERT · animal_case, animal_weight, case_adoption, case_follow_up, case_handover, case_note, catalog_entry, execution_record, execution_verification, farm_sensor, health_signal, plan_step, prescription_event, prescription_line, prescription_review, prevention_assignment, prevention_handover, stock_event<br>AFTER INSERT OR UPDATE · account, admin_grant, animal, animal_assignment, batch_balance, care_plan, case_incident, case_round, catalog_revision, clinical_case, consultation, device_session, document_revision, execution_task, farm, health_file, herd_batch, house, incident, incident_supplement, index_job, inspection_correction, inspection_plan, inspection_record, inspection_task, invitation, knowledge_base, knowledge_file, knowledge_source, manager_handover, medicine_stock_threshold, membership, model_profile, pen, prescription, prevention_execution, prevention_plan, prevention_revision, prevention_target, review_assignment, role_grant, stock_entry, stock_review, vet_shift, work_item<br>AFTER UPDATE OF case_id · health_signal |
| `case_inbox` | 1 | AFTER INSERT · case_incident |
| `check_assignment_capacity` | 2 | AFTER INSERT OR UPDATE · animal_assignment<br>AFTER UPDATE · batch_balance |
| `check_plan_steps` | 1 | AFTER INSERT OR UPDATE OF follow_up_due_at · care_plan |
| `check_stock_time` | 1 | BEFORE INSERT · stock_event |
| `enqueue_external_reminder` | 1 | AFTER INSERT · notification |
| `finish_info` | 1 | AFTER INSERT · incident_supplement |
| `flag_withdrawn_adoptions` | 1 | AFTER UPDATE OF status · document_revision |
| `guard_animal_history` | 1 | BEFORE DELETE OR UPDATE · animal_assignment |
| `guard_plan_position` | 1 | BEFORE UPDATE · care_plan |
| `handover_rx` | 1 | AFTER INSERT · case_handover |
| `hold_moved_inspections` | 1 | AFTER UPDATE OF location_version · batch_balance |
| `hold_prevention_assignment` | 1 | BEFORE UPDATE OF assignee, queue · work_item |
| `incident_notice` | 1 | AFTER INSERT · incident_event |
| `invalidate_exports` | 5 | AFTER UPDATE · account, farm, membership, report_permission, role_grant |
| `log_export_stop` | 1 | AFTER UPDATE · report_export |
| `notify_work` | 1 | AFTER INSERT OR UPDATE OF status, round_no · work_item |
| `on_farm_freeze` | 1 | AFTER UPDATE OF status · farm |
| `project_governance_work` | 2 | AFTER INSERT OR UPDATE OF status · invitation, manager_handover |
| `protect_rx` | 2 | BEFORE INSERT · prescription_line<br>BEFORE UPDATE · prescription |
| `reject_audit_edit` | 38 | BEFORE DELETE OR UPDATE OR TRUNCATE · animal_case, animal_weight, audit_change, audit_event, business_evidence, case_adoption, case_disease_assessment, case_follow_up, case_handover, case_note, catalog_evidence, chunk_embedding, consultation_grant, document_artifact, document_review, execution_record, execution_verification, incident_event, knowledge_chunk, medicine_stock_event, medicine_supply, message_citation, model_call, plan_step, prescription_event, prescription_line, prescription_lot, prescription_review, prescription_stock_action, prevention_assignment, prevention_execution, prevention_handover, prevention_revision, publication_event, retrieval_probe, sensor_sample, stock_entry, stock_event |
| `release_duties` | 2 | AFTER UPDATE OF enabled · account, pen |
| `release_triage` | 2 | AFTER UPDATE OF assignee · work_item<br>AFTER UPDATE OF assignee, queue · work_item |
| `remember_triage_candidates` | 1 | AFTER UPDATE · work_item |
| `reviewer_inbox` | 1 | AFTER UPDATE OF admin · account |
| `revoke_email_reminder` | 1 | AFTER UPDATE OF email, email_verified_at · user_profile |
| `rx_hold_notice` | 1 | AFTER UPDATE OF status · prescription |
| `rx_revoke_assignment` | 1 | BEFORE UPDATE OF assignee, queue · work_item |
| `snapshot_prevention` | 1 | AFTER INSERT OR UPDATE OF revision · prevention_target |
| `stop_external_reminder` | 1 | AFTER UPDATE · reminder_subscription |
| `stop_moved_execution` | 1 | AFTER UPDATE OF location_version · batch_balance |
| `trace_field_job` | 2 | AFTER INSERT OR UPDATE · work_item<br>AFTER UPDATE · work_item |
| `validate_build_vector` | 1 | BEFORE INSERT · chunk_embedding |
| `validate_plan_step` | 1 | BEFORE INSERT · plan_step |

## 普通函数

`audit_entity_fields`、`audit_fields`、`cancel_farm_dispatch`、`conversation_allowed`、`covers_case`、`deliver_work`、`knowledge_reader`、`pause_invalid_rx`、`plan_positions`、`prevention_positions`、`readable_incidents`、`readable_knowledge`、`stock_conflict`、`stock_review_snapshot`、`stop_farm_ingestion`、`stop_handed_over_rx`、`visible_citations`。
