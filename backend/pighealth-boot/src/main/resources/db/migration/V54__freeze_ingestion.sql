-- Abort the lease so the parser cannot commit a late result after restoration.
create function stop_farm_ingestion(target uuid) returns void language plpgsql as $$
begin
 with stopped as (
  update index_job set state='FAILED',error_code='FARM_FROZEN',lease_until=null,
   finished_at=clock_timestamp(),row_version=row_version+1
  where farm_id=target and state in ('RUNNING','QUEUED') returning revision_id
 ), failed as (
  update document_revision set status='FAILED',row_version=row_version+1
  where id in (select revision_id from stopped) returning id
 )
 insert into audit_event(actor,farm_id,action,subject,request_id)
 select null,target,'INDEX_FAILED',id,gen_random_uuid() from failed;
end $$;

select stop_farm_ingestion(id) from farm where status='FROZEN';

create or replace function on_farm_freeze() returns trigger language plpgsql as $$
begin
 perform cancel_farm_dispatch(new.id);
 perform stop_farm_ingestion(new.id);
 return new;
end $$;
