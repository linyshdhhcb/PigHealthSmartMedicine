-- V91. Run on a restored copy with psql -X -v ON_ERROR_STOP=1 -f ...
begin isolation level repeatable read read only;
set local statement_timeout='30s';

-- All violation counts should be zero. Never repair grants or plans automatically.
select 'admin_flag' as invariant, count(*) as violations from account a
where a.admin is distinct from exists (
    select from admin_grant g where g.account_id=a.id and g.revoked_at is null)
union all
select 'missing_first_step', count(*) from care_plan p
where not exists (select from plan_step s where (s.farm_id,s.plan_id,s.ordinal)=(p.farm_id,p.id,1))
union all
select 'step_deadline', count(*) from care_plan p join plan_step s
    on (p.farm_id,p.id)=(s.farm_id,s.plan_id) where s.due_at>=p.follow_up_due_at
union all
select 'duplicate_handover_version', count(*) from (
    select farm_id,plan_id,plan_version from prevention_handover
    group by farm_id,plan_id,plan_version having count(*)>1
) duplicates;

-- Optional extensions. Parent population includes rows ineligible for the extension.
select 'user_profile' as extension, count(*) as parents, count(b.account_id) as linked
from account a left join user_profile b on b.account_id=a.id
union all select 'health_signal_rule', count(*), count(b.farm_id)
from farm a left join health_signal_rule b on b.farm_id=a.id
union all select 'execution_verification', count(*), count(b.record_id)
from execution_record a left join execution_verification b on (b.farm_id,b.record_id)=(a.farm_id,a.id)
union all select 'adoption_warning', count(*), count(b.adoption_id)
from case_adoption a left join adoption_warning b on b.adoption_id=a.id
union all select 'medicine_supply', count(*), count(b.event_id)
from medicine_stock_event a left join medicine_supply b on (b.farm_id,b.lot_id,b.event_id)=(a.farm_id,a.lot_id,a.id);

select 'case_handover' as history, count(*) as events, count(distinct (farm_id,case_id)) as subjects from case_handover
union all select 'prevention_handover', count(*), count(distinct (farm_id,plan_id)) from prevention_handover;

-- Candidate keys include composite and self-referencing relationships.
select f.conrelid::regclass as child, pg_get_constraintdef(f.oid) as relation
from pg_constraint f
where f.connamespace='public'::regnamespace and f.contype='f'
  and exists (select from pg_constraint k where k.conrelid=f.conrelid
              and k.contype in ('u','p') and k.conkey <@ f.conkey)
order by child,2;
rollback;
