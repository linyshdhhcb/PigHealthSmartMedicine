alter table audit_event alter column actor drop not null;
alter table audit_event add column outcome text not null default 'SUCCESS'
    check (outcome in ('SUCCESS','DENIED','FAILED'));
create index audit_page on audit_event(farm_id,happened_at desc,id desc);

-- Snapshots share the command transaction and trace. Never serialize arbitrary columns to disk.
create table audit_change (
    seq bigint generated always as identity primary key,
    request_id uuid not null,
    farm_id uuid references farm,
    entity text not null,
    before_state jsonb,
    after_state jsonb
);
create index change_trace on audit_change(request_id,farm_id,seq);

create function audit_fields(row_data jsonb) returns jsonb language sql immutable as $$
    select jsonb_object_agg(key,value) from jsonb_each(row_data)
    where key in ('id','account_id','membership_id','status','enabled','admin','role','row_version',
        'valid_to','house_id','pen_id','batch_id','head_count','location_version','delta',
        'archived_at','revoked_at','target','incoming','outgoing','expires_at','assignee',
        'round_no','due_at','priority','read_at','active_space_id','context_epoch','code')
$$;

create function capture_change() returns trigger language plpgsql as $$
declare
    trace uuid := nullif(current_setting('muzhi.trace', true),'')::uuid;
    scope_id uuid;
begin
    if trace is null then return new; end if;
    if tg_table_name='farm' then
        scope_id := null;
    else
        scope_id := (to_jsonb(new)->>'farm_id')::uuid;
    end if;
    insert into audit_change(request_id,farm_id,entity,before_state,after_state)
    values(trace,scope_id,tg_table_name,case when tg_op='UPDATE' then audit_fields(to_jsonb(old)) end,
           audit_fields(to_jsonb(new)));
    return new;
end $$;

do $$
declare tab text;
begin
    foreach tab in array array['account','admin_grant','farm','membership','invitation','role_grant',
        'manager_handover','house','pen','herd_batch','batch_balance','stock_entry','device_session']
    loop
        execute format('create trigger capture after insert or update on %I for each row execute function capture_change()',tab);
    end loop;
end $$;

create function reject_audit_edit() returns trigger language plpgsql as $$
begin
    raise exception 'Audit history is append only';
end $$;
create trigger immutable_events before update or delete or truncate on audit_event
    for each statement execute function reject_audit_edit();
create trigger immutable_changes before update or delete or truncate on audit_change
    for each statement execute function reject_audit_edit();
