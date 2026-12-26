-- Offline V96 browser-demo clone only. All identities and shifts are synthetic.
-- Keep the single manager and the existing reporter. Create incidents via HTTP.
\set ON_ERROR_STOP on
begin;
set local search_path = pg_catalog, public;
do $fixture$
declare
    demo_farm constant uuid := 'a2740000-0000-4000-8000-000000000010';
    manager_id constant uuid := 'a2740000-0000-4000-8000-000000000002';
    reporter_id constant uuid := 'a2740000-0000-4000-8000-000000000004';
    demo_pen constant uuid := 'a2740000-0000-4000-8000-000000000013';
begin
    if current_database() <> 'muzhi_qa_demo_perfhotseed' or current_user <> 'pighealth'
       or inet_server_addr() is not null
       or exists (select from pg_stat_activity where datname=current_database() and pid<>pg_backend_pid())
       or (select max(version::int) from flyway_schema_history where success) is distinct from 96
       or (select count(*) from account) <> 5
       or (select count(*) from work_item) <> 21 or (select count(*) from notification) <> 81
       or exists (select from device_session) or exists (select from identity_binding)
       or exists (select from on_call where farm_id=demo_farm and pen_id=demo_pen)
       or not exists (
         select from farm f join farm_supervisor s on s.farm_id=f.id
         join account a on a.id=s.account_id
         where f.id=demo_farm and f.code='DEMO_LOCAL' and f.status='ACTIVE'
           and a.id=manager_id and a.login_norm='demo_manager' and a.enabled and not a.admin)
       or not exists (
         select from account a join duty_candidate c on c.account_id=a.id
         join batch_balance b on b.farm_id=c.farm_id and b.pen_id=c.pen_id
         where a.id=reporter_id and a.login_norm='demo_worker' and a.password_hash is not null
           and a.enabled and not a.admin and c.farm_id=demo_farm and c.pen_id=demo_pen
           and c.role='WORKER' and b.head_count>0)
    then raise exception 'Expected an unused local V96 contention seed with an eligible reporter';
    end if;

    -- Copy the demo credential entirely inside PostgreSQL. No real bindings.
    insert into account(login_norm,password_hash)
    select 'hotvet_'||lpad(i::text,2,'0'),a.password_hash
    from account a cross join generate_series(1,64) i where a.id=reporter_id;

    insert into membership(farm_id,account_id,status)
    select demo_farm,id,'ACTIVE' from account where login_norm ~ '^hotvet_[0-9]{2}$';

    insert into role_grant(farm_id,membership_id,role,pen_id,granted_by,granted_at,vet_verified_at)
    select demo_farm,m.id,'VET',demo_pen,manager_id,now(),now()
    from membership m join account a on a.id=m.account_id
    where m.farm_id=demo_farm and a.login_norm ~ '^hotvet_[0-9]{2}$';

    insert into vet_shift(farm_id,member_id,starts_at,ends_at)
    select demo_farm,c.member_id,now()-interval '1 minute',now()+interval '12 hours'
    from duty_candidate c
    where c.farm_id=demo_farm and c.pen_id=demo_pen and c.role='VET'
      and c.login_norm ~ '^hotvet_[0-9]{2}$';

    if (select count(*) from account) <> 69
       or (select count(*) from farm_supervisor where farm_id=demo_farm) <> 1
       or (select count(*) from on_call where farm_id=demo_farm and pen_id=demo_pen) <> 64
       or (select count(distinct a.id) from on_call v join account a on a.id=v.account_id
           where v.farm_id=demo_farm and v.pen_id=demo_pen and a.enabled and not a.admin
             and a.login_norm ~ '^hotvet_[0-9]{2}$') <> 64
       or exists (select from device_session) or exists (select from identity_binding)
    then raise exception 'Incomplete or unexpected on-call roster';
    end if;
end $fixture$;
commit;
analyze;
