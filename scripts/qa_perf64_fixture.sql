-- Only for an offline local V96 browser-demo clone. All identities are synthetic.
-- Keep the one existing DEMO_LOCAL manager. Add 8 vets and 55 workers.
\set ON_ERROR_STOP on
begin;
set local search_path = pg_catalog, public;
do $fixture$
declare
    demo_farm constant uuid := 'a2740000-0000-4000-8000-000000000010';
    manager_id constant uuid := 'a2740000-0000-4000-8000-000000000002';
    demo_pen constant uuid := 'a2740000-0000-4000-8000-000000000013';
begin
    if current_database() <> 'muzhi_qa_demo_perf64seed' or current_user <> 'pighealth'
       or inet_server_addr() is not null
       or exists (select from pg_stat_activity where datname=current_database() and pid<>pg_backend_pid())
       or (select max(version::int) from flyway_schema_history where success) is distinct from 96
       or (select count(*) from account) <> 5
       or (select count(*) from work_item) <> 21 or (select count(*) from notification) <> 81
       or exists (select from device_session) or exists (select from identity_binding)
       or not exists (
         select from farm f join farm_supervisor s on s.farm_id=f.id
         join account a on a.id=s.account_id
         join pen p on p.farm_id=f.id
         where f.id=demo_farm and f.code='DEMO_LOCAL' and f.status='ACTIVE'
           and a.id=manager_id and a.login_norm='demo_manager' and a.enabled and not a.admin
           and p.id=demo_pen and p.enabled)
       or not exists (
         select from account where id='a2740000-0000-4000-8000-000000000004'
           and login_norm='demo_worker' and password_hash is not null and enabled and not admin)
    then raise exception 'Expected an unused local V96 browser-demo performance seed';
    end if;

    -- No credentials cross the database boundary. No new managers or global grants.
    insert into account(login_norm,password_hash)
    select 'perf64_'||lpad(i::text,2,'0'),a.password_hash
    from account a cross join generate_series(2,64) i where a.login_norm='demo_worker';

    insert into membership(farm_id,account_id,status)
    select demo_farm,id,'ACTIVE' from account where login_norm ~ '^perf64_[0-9]{2}$';

    insert into role_grant(farm_id,membership_id,role,pen_id,granted_by,granted_at,vet_verified_at)
    select demo_farm,m.id,case when right(a.login_norm,2)<'10' then 'VET' else 'WORKER' end,
           demo_pen,manager_id,now(),case when right(a.login_norm,2)<'10' then now() end
    from membership m join account a on a.id=m.account_id
    where m.farm_id=demo_farm and a.login_norm ~ '^perf64_[0-9]{2}$';

    -- Use actual eligible assignments and delivery triggers. NORMAL open work
    -- produces exactly one ASSIGNED event, with no broadcast to the manager.
    insert into work_item(space,farm_id,kind,title,assignee,role,pen_id,priority,due_at,created_at)
    select 'FARM',demo_farm,'DUTY',
           'PERF64-'||right(c.login_norm,2)||'-'||lpad(i::text,4,'0'),
           c.account_id,c.role,demo_pen,'NORMAL',
           now()+interval '1 day'-i*interval '1 minute',now()-i*interval '1 minute'
    from duty_candidate c cross join generate_series(1,320) i
    where c.farm_id=demo_farm and c.pen_id=demo_pen and c.login_norm ~ '^perf64_[0-9]{2}$';

    if (select count(*) from account) <> 68
       or (select count(*) from work_item) <> 20181
       or (select count(*) from notification) <> 20241
       or (select count(*) from (
          select c.account_id from duty_candidate c
          join work_item w on w.farm_id=c.farm_id and w.pen_id=c.pen_id
             and w.assignee=c.account_id and w.role=c.role
          join notification n on n.work_id=w.id and n.recipient=c.account_id and n.round_no=w.round_no
          where c.farm_id=demo_farm and c.pen_id=demo_pen and c.login_norm ~ '^perf64_[0-9]{2}$'
            and w.kind='DUTY' and w.status='OPEN' and w.priority='NORMAL'
            and n.event='ASSIGNED' and n.read_at is null
          group by c.account_id having count(distinct w.id)=320
       ) recipients) <> 63
    then raise exception 'Incomplete user, work or notification fixture';
    end if;
end $fixture$;
commit;
analyze;
