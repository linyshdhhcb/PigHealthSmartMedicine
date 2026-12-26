-- V96 performance test ONLY. Run on an unused local clone before starting the API.
-- Add closed history, open assignments and unread notices in the same ratio for both roles.
\set ON_ERROR_STOP on
begin;
do $$
begin
  if current_database() <> 'muzhi_qa_demo_perffixture'
    or (select count(*) from account) <> 5 or exists(select from identity_binding)
    or (select count(*) from work_item) <> 21 or (select count(*) from notification) <> 81
    or (select max(version::int) from flyway_schema_history where success) <> 96
    or exists(select from pg_stat_activity where datname=current_database() and pid<>pg_backend_pid())
  then raise exception 'Expected an unused V96 performance fixture clone';
  end if;
end $$;

with candidates as (
  select distinct on (c.account_id) c.farm_id,c.account_id,c.pen_id,c.role
  from duty_candidate c join account a on a.id=c.account_id join farm f on f.id=c.farm_id
  where f.code='DEMO_LOCAL' and ((a.login_norm='demo_worker' and c.role='WORKER')
    or (a.login_norm='demo_vet' and c.role='VET'))
  order by c.account_id,c.pen_id
)
  insert into work_item(space,farm_id,kind,title,assignee,role,pen_id,priority,due_at,
                        created_at,status,closed_at,resolution)
  select 'FARM',farm_id,'DUTY','交接记录核对 '||n,account_id,role,pen_id,'NORMAL',
    t + interval '24 hours',t,case when n<=150 then 'OPEN' else 'DONE' end,
    case when n>150 then t + interval '1 minute' end,
    case when n>150 then '当班已核实' end
  from candidates cross join generate_series(1,3000) n
  cross join lateral (select now()-interval '2 minutes'*n as t) stamp;
-- Use the real delivery trigger. Managers also receive the completed-task notice.
update notification n set created_at=w.created_at, read_at=w.closed_at
from work_item w where w.id=n.work_id and w.kind='DUTY';

do $$
begin
  if (select count(*) from work_item)<>6021 or (select count(*) from notification)<>11781
    then raise exception 'Incomplete QA fixture'; end if;
end $$;
commit;
analyze;
