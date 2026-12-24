alter table case_note drop constraint case_note_kind_check,
 add check(kind in ('FACT','QUESTION','OPINION','CONFIRMATION','AI_DRAFT'));
alter table ai_conversation add column case_id uuid,add column house_id uuid,add column window_days int,
 add foreign key(farm_id,case_id) references clinical_case(farm_id,id),
 add foreign key(farm_id,house_id) references house(farm_id,id),
 add check(window_days between 1 and 90),
 add check(house_id is null or window_days is not null),
 add check(num_nonnulls(case_id,window_days)<=1 and (not public_only or num_nonnulls(case_id,window_days)=0));

-- Same row-level access as the incident list. Never project notes, people or file metadata.
create function readable_incidents(f uuid,u uuid)
returns table(id uuid,house_id uuid,received_at timestamptz,progress text,priority text) language sql stable as $$
 select i.id,i.house_id,i.received_at,t.progress,i.priority
 from incident i join triage_source t on t.id=i.id where i.farm_id=f and (
 exists(select from membership m join role_grant g on g.membership_id=m.id and g.farm_id=m.farm_id
 where m.farm_id=f and m.account_id=u and m.status='ACTIVE' and g.role='FARM_MANAGER'
 and g.revoked_at is null and (g.valid_to is null or g.valid_to>statement_timestamp()))
 or exists(select from duty_candidate c where c.farm_id=f and c.account_id=u and c.pen_id=i.pen_id and i.reporter=u)
 or exists(select from triage_actor a where a.id=i.id and a.account_id=u)
 or exists(select from work_state w where w.source_id=i.id and w.kind='INFO' and w.assignee=u and w.current_status='OPEN'))
$$;
create function conversation_allowed(v ai_conversation) returns boolean language sql stable as $$
 select (v.case_id is null or exists(select from accessible_case k join duty_candidate a on a.farm_id=k.farm_id and a.account_id=k.owner_vet_id and a.role='VET'
 where k.id=v.case_id and k.farm_id=v.farm_id and k.owner_vet_id=v.owner_id))
 and (v.house_id is null or exists(select from house h where h.id=v.house_id and h.farm_id=v.farm_id and (
 exists(select from farm_supervisor s where s.farm_id=h.farm_id and s.account_id=v.owner_id)
 or exists(select from pen p join duty_candidate c on c.pen_id=p.id where p.house_id=h.id and c.account_id=v.owner_id))))
$$;
create table business_evidence(
 message_id uuid primary key references ai_message,
 kind text not null check(kind in ('INCIDENT_STATS','CASE')),
 as_of timestamptz not null default statement_timestamp(),
 case_version bigint,round_id uuid references case_round,
 incident_ids uuid[] not null, facts jsonb not null,
 check((kind='CASE')=(case_version is not null and round_id is not null))
);
create trigger immutable_business_evidence before update or delete or truncate on business_evidence for each statement execute function reject_audit_edit();

create view readable_facts as
 select b.*,v.farm_id,v.owner_id,v.case_id,v.house_id,v.window_days from business_evidence b
 join ai_message m on m.id=b.message_id join ai_conversation v on v.id=m.conversation_id
 where conversation_allowed(v) and (
 (b.kind='CASE' and not exists(select from unnest(b.incident_ids) i where not exists(
 select from case_incident l where l.case_id=v.case_id and l.incident_id=i and l.ended_at is null)))
 or (b.kind='INCIDENT_STATS' and not exists(select from unnest(b.incident_ids) i where not exists(
 select from readable_incidents(v.farm_id,v.owner_id) x where x.id=i))));

create table case_adoption(
 id uuid primary key default gen_random_uuid(),farm_id uuid not null,case_id uuid not null,round_id uuid not null,
 note_id uuid not null unique,message_id uuid not null unique references business_evidence,
 selected_evidence text[] not null,confirmed_by uuid not null references account,confirmed_at timestamptz not null default clock_timestamp(),
 foreign key(farm_id,case_id,round_id,note_id) references case_note(farm_id,case_id,round_id,id)
);
create trigger immutable_adoptions before update or delete or truncate on case_adoption for each statement execute function reject_audit_edit();
create trigger capture after insert on case_adoption for each row execute function capture_change();
create table adoption_warning(
 adoption_id uuid primary key references case_adoption,created_at timestamptz not null default clock_timestamp()
);
create function flag_withdrawn_adoptions() returns trigger language plpgsql as $$
begin
 if new.status='WITHDRAWN' and old.status<>'WITHDRAWN' then
  with flagged as (
    insert into adoption_warning(adoption_id)
    select a.id from case_adoption a join message_citation k on k.message_id=a.message_id
    where k.revision_id=new.id and k.key=any(a.selected_evidence)
    on conflict do nothing returning adoption_id
  )
  insert into notification(work_id,recipient,event,round_no)
  select w.id,c.owner_vet_id,'ADOPTION_RECHECK_'||a.id,w.round_no from flagged f
  join case_adoption a on a.id=f.adoption_id join clinical_case c on c.id=a.case_id
  join work_item w on w.source_id=c.id and w.kind='CASE' and w.farm_id=c.farm_id
  on conflict do nothing;
 end if;
 return new;
end $$;
create trigger adoption_recheck after update of status on document_revision for each row execute function flag_withdrawn_adoptions();
