create table animal(
 id uuid primary key default gen_random_uuid(),farm_id uuid not null references farm,
 ear_tag varchar(60) not null check(btrim(ear_tag)<>''),status text not null default 'ACTIVE' check(status in ('ACTIVE','EXITED')),
 created_at timestamptz not null default clock_timestamp(),row_version bigint not null default 1,unique(farm_id,id)
);
create unique index animal_ear_tag on animal(farm_id,upper(ear_tag));
create table animal_assignment(
 id uuid primary key default gen_random_uuid(),farm_id uuid not null,animal_id uuid not null,
 batch_id uuid not null,pen_id uuid not null,from_at timestamptz not null default clock_timestamp(),to_at timestamptz,
 inbound_id uuid,outbound_id uuid,unique(farm_id,animal_id,id),
 foreign key(farm_id,animal_id) references animal(farm_id,id),
 foreign key(farm_id,batch_id,pen_id) references batch_balance(farm_id,batch_id,pen_id),
 foreign key(farm_id,inbound_id) references stock_event(farm_id,id),
 foreign key(farm_id,outbound_id) references stock_event(farm_id,id),
 check((to_at is null)=(outbound_id is null)),check(to_at>=from_at)
);
create unique index animal_current on animal_assignment(animal_id) where to_at is null;
create index animal_position on animal_assignment(farm_id,batch_id,pen_id) where to_at is null;
create table animal_case(
 id uuid primary key default gen_random_uuid(),farm_id uuid not null,animal_id uuid not null,assignment_id uuid not null,
 case_id uuid not null,incident_id uuid not null,linked_by uuid not null references account,
 created_at timestamptz not null default clock_timestamp(),unique(animal_id,incident_id,case_id),
 foreign key(farm_id,animal_id,assignment_id) references animal_assignment(farm_id,animal_id,id),
 foreign key(farm_id,case_id,incident_id) references case_incident(farm_id,case_id,incident_id)
);
create trigger capture after insert or update on animal for each row execute function capture_change();
create trigger capture after insert or update on animal_assignment for each row execute function capture_change();
create trigger capture after insert on animal_case for each row execute function capture_change();
create trigger immutable before update or delete or truncate on animal_case for each statement execute function reject_audit_edit();
create index animal_cases on animal_case(farm_id,case_id,incident_id);
create index animal_inbound on animal_assignment(inbound_id) where inbound_id is not null;
create index animal_outbound on animal_assignment(outbound_id) where outbound_id is not null;

create function guard_animal_history() returns trigger language plpgsql as $$
begin
 if tg_op='DELETE' or old.to_at is not null or new.to_at is null
    or (to_jsonb(old)-array['to_at','outbound_id']) is distinct from (to_jsonb(new)-array['to_at','outbound_id'])
 then raise exception 'animal history is immutable' using errcode='23514'; end if;
 return new;
end $$;
create trigger keep_history before update or delete on animal_assignment for each row execute function guard_animal_history();

create function check_assignment_capacity() returns trigger language plpgsql as $$
begin
 if exists(select from batch_balance b where b.farm_id=new.farm_id and b.batch_id=new.batch_id and b.pen_id=new.pen_id
   and b.head_count < (select count(*) from animal_assignment a where a.farm_id=b.farm_id
       and a.batch_id=b.batch_id and a.pen_id=b.pen_id and a.to_at is null))
 then raise exception 'tagged count exceeds balance' using errcode='23514'; end if;
 return null;
end $$;
create constraint trigger capacity after insert or update on animal_assignment deferrable initially deferred
 for each row execute function check_assignment_capacity();
create constraint trigger capacity after update on batch_balance deferrable initially deferred
 for each row execute function check_assignment_capacity();

create view animal_history as
 select a.farm_id,a.id,a.ear_tag,a.status,a.row_version,q.id assignment_id,q.from_at,q.to_at,q.batch_id,q.pen_id,
 q.inbound_id,q.outbound_id,b.code batch,n.name pen,h.name house
 from animal a join animal_assignment q on q.animal_id=a.id join herd_batch b on b.id=q.batch_id
 join pen n on n.id=q.pen_id join house h on h.id=n.house_id;
