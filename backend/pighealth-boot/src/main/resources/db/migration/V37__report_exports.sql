create table report_permission(
 id uuid primary key default gen_random_uuid(),
 grant_id uuid not null references role_grant,
 granted_by uuid not null references account,
 created_at timestamptz not null default clock_timestamp(),
 revoked_at timestamptz
);
create unique index active_report_permission on report_permission(grant_id) where revoked_at is null;

create table report_export(
 id uuid primary key default gen_random_uuid(),
 actor uuid not null references account,
 farm_id uuid references farm,
 permission_id uuid references report_permission,
 filters jsonb not null,
 state text not null default 'PENDING' check(state in ('PENDING','READY','CANCELLED','EXPIRED')),
 created_at timestamptz not null default clock_timestamp(),
 expires_at timestamptz not null default clock_timestamp()+interval '15 minutes',
 generated_at timestamptz,
 cleaned_at timestamptz,
 check((farm_id is null)=(permission_id is null))
);
create index export_actor on report_export(actor,farm_id,created_at desc);
create index export_cleanup on report_export(expires_at) where cleaned_at is null;

create function invalidate_exports() returns trigger language plpgsql as $$
begin
 if tg_table_name='role_grant' then
   update report_permission set revoked_at=clock_timestamp() where grant_id=new.id and revoked_at is null;
 elsif tg_table_name='membership' then
   update report_permission set revoked_at=clock_timestamp() where revoked_at is null and grant_id in
     (select id from role_grant where membership_id=new.id);
 elsif tg_table_name='report_permission' then
   update report_export set state='CANCELLED' where permission_id=new.id and state in ('PENDING','READY');
 elsif tg_table_name='farm' then
   update report_export set state='CANCELLED' where farm_id=new.id and state in ('PENDING','READY');
 elsif tg_table_name='account' then
   update report_export set state='CANCELLED' where actor=new.id and (not new.enabled or farm_id is null) and state in ('PENDING','READY');
 end if;
 return new;
end $$;
create trigger report_role after update on role_grant for each row when(new.revoked_at is not null or old.valid_to is distinct from new.valid_to or old.role<>new.role) execute function invalidate_exports();
create trigger report_member after update on membership for each row when(new.status<>'ACTIVE') execute function invalidate_exports();
create trigger report_revoke after update on report_permission for each row when(new.revoked_at is not null) execute function invalidate_exports();
create trigger report_farm after update on farm for each row when(new.status<>'ACTIVE') execute function invalidate_exports();
create trigger report_account after update on account for each row when(not new.enabled or (old.admin and not new.admin)) execute function invalidate_exports();

create function log_export_stop() returns trigger language plpgsql as $$
begin
 insert into audit_event(actor,farm_id,action,subject,reason,request_id)
 values(new.actor,new.farm_id,'EXPORT_'||new.state,new.id,
 case when new.state='EXPIRED' then '下载时限已过' else '导出授权或访问范围失效' end,gen_random_uuid());
 return new;
end $$;
create trigger log_export_stop after update on report_export for each row when(new.state in ('CANCELLED','EXPIRED') and old.state<>new.state) execute function log_export_stop();
