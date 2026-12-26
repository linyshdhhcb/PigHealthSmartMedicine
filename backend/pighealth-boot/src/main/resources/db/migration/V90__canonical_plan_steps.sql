-- Upgrade only exact V41 copies. No automatic reconstruction of missing clinical records.
set local lock_timeout = '5s';
lock table care_plan in access exclusive mode;
lock table plan_step in share mode;
do $$
begin
    if exists (
        select from care_plan p
        left join plan_step s on (s.farm_id,s.plan_id,s.ordinal)=(p.farm_id,p.id,1)
        where s.plan_id is null or
              (p.content,p.feedback_required,p.worker_id,p.due_at)
              is distinct from (s.content,s.feedback_required,s.worker_id,s.due_at)
    ) then
        raise exception 'First step missing or inconsistent. Review the original plan before upgrading.';
    end if;
end $$;

-- validate_plan_step checks new steps. Cover the reverse direction on header changes.
create function check_plan_steps() returns trigger language plpgsql as $$
begin
    if not exists (select from plan_step where farm_id=new.farm_id and plan_id=new.id and ordinal=1)
       or exists (select from plan_step where farm_id=new.farm_id and plan_id=new.id
                    and due_at>=new.follow_up_due_at) then
        raise exception 'A first step and deadlines before follow-up are required' using errcode='23514';
    end if;
    return null;
end $$;
create constraint trigger complete_plan_steps
    after insert or update of follow_up_due_at on care_plan
    deferrable initially deferred for each row execute function check_plan_steps();

alter table care_plan drop column content, drop column feedback_required,
    drop column worker_id, drop column due_at;
comment on table care_plan is '病例处置方案版本，首项与后续指令均由方案步骤保存';
comment on column plan_step.ordinal is '方案内步骤序号，1 为主指令，2 至 20 为追加步骤';
