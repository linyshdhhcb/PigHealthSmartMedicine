alter table health_signal add column case_id uuid,
 add foreign key(farm_id,case_id) references clinical_case(farm_id,id);
comment on column health_signal.case_id is '最近转办所关联的本场病例';
alter table work_item drop constraint work_item_check2, drop constraint work_item_check4,
 add constraint work_scope_shape check(kind='HEALTH_SIGNAL' or
  ((kind in ('DUTY','INSPECTION','INCIDENT','INFO','EXECUTION','CASE','RX_REVIEW','RX_EXECUTION','PREVENTION')) =
   (role is not null and pen_id is not null))),
 add constraint signal_work_scope check(kind<>'HEALTH_SIGNAL' or (space='FARM' and (
   (queue is not distinct from 'MANAGER' and role is null and pen_id is null) or
   (assignee is not null and role is not distinct from 'VET' and pen_id is not null))));
create trigger signal_case_audit after update of case_id on health_signal for each row execute function capture_change();
