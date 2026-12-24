alter table work_item add column reminded_round integer not null default 0;

-- Revoke an assignment permanently even if the account subsequently returns.
create function release_duties() returns trigger language plpgsql as $$
begin
    if tg_table_name='account' then
        update work_item set assignee=null,queue='MANAGER',round_no=round_no+1,row_version=row_version+1
        where kind='DUTY' and status='OPEN' and assignee=new.id;
    else
        update work_item set assignee=null,queue='MANAGER',round_no=round_no+1,row_version=row_version+1
        where kind='DUTY' and status='OPEN' and farm_id=new.farm_id and pen_id=new.id;
    end if;
    return new;
end $$;
create trigger disabled_staff after update of enabled on account
    for each row when (not new.enabled) execute function release_duties();
create trigger disabled_pen after update of enabled on pen
    for each row when (not new.enabled) execute function release_duties();

-- New platform reviewers receive outstanding queue notifications, never older completed items.
create function reviewer_inbox() returns trigger language plpgsql as $$
begin
    if new.admin then
        insert into notification(work_id,recipient,event,round_no)
        select id,new.id,'ASSIGNED',round_no from work_item
        where queue='ADMIN' and status='OPEN' and due_at>now() on conflict do nothing;
    end if;
    return new;
end $$;
create trigger new_reviewer after update of admin on account for each row execute function reviewer_inbox();
