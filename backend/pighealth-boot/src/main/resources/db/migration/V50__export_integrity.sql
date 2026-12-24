alter table export_object add column digest text, add column size_bytes integer;

-- Old bytes have no trusted digest. Keep task history and let normal cleanup reclaim them.
create or replace function log_export_stop() returns trigger language plpgsql as $$
begin
 insert into audit_event(actor,farm_id,action,subject,reason,request_id)
 values(new.actor,new.farm_id,'EXPORT_'||new.state,new.id,
 case when new.state='EXPIRED' then '下载时限已过'
      when old.state='READY' and exists(select from export_object where export_id=new.id and published and digest is null)
      then '旧版导出缺少完整性记录，请重新申请'
      else '导出授权或访问范围失效' end,gen_random_uuid());
 return new;
end $$;

update report_export set state=case when expires_at<=clock_timestamp() then 'EXPIRED' else 'CANCELLED' end
where state='READY';
update export_object set published=false where published;
alter table export_object add constraint export_integrity check (
 (not published and digest is null and size_bytes is null) or
 (published and digest is not null and digest ~ '^[a-f0-9]{64}$'
  and size_bytes is not null and size_bytes between 1 and 2147483646)
);
