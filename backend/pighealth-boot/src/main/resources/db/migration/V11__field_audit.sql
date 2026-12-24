-- Body text, checklist answers and object keys stay in the protected business tables.
create or replace function audit_fields(row_data jsonb) returns jsonb language sql immutable as $$
    select jsonb_object_agg(key,value) from jsonb_each(row_data)
    where key in ('id','account_id','membership_id','status','enabled','admin','role','row_version',
        'valid_to','house_id','pen_id','batch_id','head_count','location_version','delta',
        'archived_at','revoked_at','target','incoming','outgoing','expires_at','assignee',
        'round_no','due_at','priority','read_at','active_space_id','context_epoch','code',
        'next_at','plan_id','task_id','record_id','slot_start','outcome','observed_count','occurred_at',
        'affected_count','count_unknown','attachment_pending','incident_id','supplement_id',
        'member_id','starts_at','ends_at','source_id','queue','kind','reminded_round')
$$;

-- Clock jobs have no authenticated actor. Record only the affected source and safe state.
create function trace_field_job() returns trigger language plpgsql as $$
declare
    trace uuid := gen_random_uuid();
    event_name text;
begin
    if tg_op='INSERT' then
        event_name := 'INSPECTION_DISPATCH';
    elsif new.reminded_round>old.reminded_round then
        event_name := 'FIELD_OVERDUE';
    elsif new.round_no>old.round_no and new.queue='MANAGER' then
        event_name := 'FIELD_NEEDS_ASSIGNMENT';
    else
        return new;
    end if;
    insert into audit_event(actor,farm_id,action,subject,request_id) values(null,new.farm_id,event_name,new.source_id,trace);
    insert into audit_change(request_id,farm_id,entity,before_state,after_state)
    values(trace,new.farm_id,'work_item',case when tg_op='UPDATE' then audit_fields(to_jsonb(old)) end,
        audit_fields(to_jsonb(new)));
    return new;
end $$;
create trigger trace_field_job after insert or update on work_item
    for each row when (new.kind in ('INSPECTION','INCIDENT') and nullif(current_setting('muzhi.trace',true),'') is null)
    execute function trace_field_job();

create index open_field_target on work_item(farm_id,pen_id,kind) where status='OPEN';
create index health_slot_target on inspection_plan(farm_id,batch_id,pen_id);
create index records_by_farm on inspection_record(farm_id,observed_at desc);
