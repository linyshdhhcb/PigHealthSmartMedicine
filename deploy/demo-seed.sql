-- LOCAL DEMO ONLY. Deliberately NOT a Flyway migration.
-- Passwords are independently salted BCrypt hashes of the requested demo password 123.123.
-- Run via scripts/seed-demo.ps1 -ConfirmLocalDemo, never in a deployed environment.
\set ON_ERROR_STOP on
begin;
select set_config('muzhi.local_demo', :'MUZHI_LOCAL_DEMO', true);
do $$
begin
  if current_setting('muzhi.local_demo',true) is distinct from 'local-only'
     or current_user <> 'pighealth'
     or inet_server_addr() is not null
     or not (current_database()='pighealth' or current_database() ~ '^muzhi_qa_demo_[a-z0-9_]+$')
     or not exists(select 1 from flyway_schema_history where version='70' and success) then
    raise exception 'Refusing demo seed outside explicitly authorized local V70+ database';
  end if;
end $$;
select set_config('muzhi.trace',gen_random_uuid()::text,true);

-- Stable IDs mean a second run cannot reset passwords, re-enable accounts, or restore revoked grants.
-- A collision with any non-fixture account or farm aborts the whole transaction.
do $$
begin
  if exists (
    select 1 from account a join (values
      ('a2740000-0000-4000-8000-000000000001'::uuid,'demo_admin'),
      ('a2740000-0000-4000-8000-000000000002'::uuid,'demo_manager'),
      ('a2740000-0000-4000-8000-000000000003'::uuid,'demo_vet'),
      ('a2740000-0000-4000-8000-000000000004'::uuid,'demo_worker')
    ) x(id,login) on a.id=x.id or a.login_norm=x.login
    where a.id<>x.id or a.login_norm<>x.login
  ) or exists(select 1 from farm where
    (id='a2740000-0000-4000-8000-000000000010'::uuid or code='DEMO_LOCAL')
    and (id<>'a2740000-0000-4000-8000-000000000010'::uuid or code<>'DEMO_LOCAL')) then
    raise exception 'Demo identity collision: existing records are unchanged';
  end if;
end $$;

insert into account(id,login_norm,password_hash,admin,enabled) values
 ('a2740000-0000-4000-8000-000000000001','demo_admin','$2b$12$tVkziB8pigdxsmtRrn9QVeNuvi.56W/qi6fqWOlzb8YaTid/XbAZa',true,true),
 ('a2740000-0000-4000-8000-000000000002','demo_manager','$2b$12$O80cqyo3pARmFTeaF2rgmu7JuIairyB1RvMipOtbkAueuf81nZ.y6',false,true),
 ('a2740000-0000-4000-8000-000000000003','demo_vet','$2b$12$KS3zFMqfDR8sx/fQZhEaFOcQph6lJO3r5scnJq4BqqfuRVtixzHzm',false,true),
 ('a2740000-0000-4000-8000-000000000004','demo_worker','$2b$12$HdYKqBRsuhs716gk34GHeegg6xT8Qu82BBneefRx1ia80TIsED8we',false,true)
on conflict(id) do nothing;
insert into admin_grant(id,account_id) values
 ('a2740000-0000-4000-8000-000000000011','a2740000-0000-4000-8000-000000000001')
on conflict(id) do nothing;

insert into farm(id,code,name,timezone,status) values
 ('a2740000-0000-4000-8000-000000000010','DEMO_LOCAL','演示猪场（仅本地测试）','Asia/Shanghai','ACTIVE')
on conflict(id) do nothing;
insert into house(id,farm_id,code,name) values
 ('a2740000-0000-4000-8000-000000000012','a2740000-0000-4000-8000-000000000010','DEMO-H1','演示一舍')
on conflict(id) do nothing;
insert into pen(id,farm_id,house_id,code,name) values
 ('a2740000-0000-4000-8000-000000000013','a2740000-0000-4000-8000-000000000010','a2740000-0000-4000-8000-000000000012','DEMO-P1','演示一栏')
on conflict(id) do nothing;
insert into membership(id,farm_id,account_id,status) values
 ('a2740000-0000-4000-8000-000000000021','a2740000-0000-4000-8000-000000000010','a2740000-0000-4000-8000-000000000002','ACTIVE'),
 ('a2740000-0000-4000-8000-000000000022','a2740000-0000-4000-8000-000000000010','a2740000-0000-4000-8000-000000000003','ACTIVE'),
 ('a2740000-0000-4000-8000-000000000023','a2740000-0000-4000-8000-000000000010','a2740000-0000-4000-8000-000000000004','ACTIVE')
on conflict(id) do nothing;
insert into role_grant(id,farm_id,membership_id,role,house_id,granted_by,granted_at,vet_verified_at) values
 ('a2740000-0000-4000-8000-000000000031','a2740000-0000-4000-8000-000000000010','a2740000-0000-4000-8000-000000000021','FARM_MANAGER',null,'a2740000-0000-4000-8000-000000000001',now(),null),
 ('a2740000-0000-4000-8000-000000000032','a2740000-0000-4000-8000-000000000010','a2740000-0000-4000-8000-000000000022','VET','a2740000-0000-4000-8000-000000000012','a2740000-0000-4000-8000-000000000002',now(),now()),
 ('a2740000-0000-4000-8000-000000000033','a2740000-0000-4000-8000-000000000010','a2740000-0000-4000-8000-000000000023','WORKER','a2740000-0000-4000-8000-000000000012','a2740000-0000-4000-8000-000000000002',now(),null)
on conflict(id) do nothing;

insert into audit_event(id,actor,farm_id,action,subject,reason,request_id) values
 ('a2740000-0000-4000-8000-000000000040','a2740000-0000-4000-8000-000000000001',null,'LOCAL_DEMO_SEED',
 'a2740000-0000-4000-8000-000000000010','Synthetic local demonstration identities only; no real veterinary qualification',current_setting('muzhi.trace')::uuid)
on conflict(id) do nothing;
commit;