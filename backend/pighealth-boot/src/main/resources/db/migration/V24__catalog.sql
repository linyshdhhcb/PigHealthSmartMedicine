alter table work_item drop constraint work_item_kind_check,
 add check(kind in ('INVITATION','HANDOVER','REVIEW','DUTY','INSPECTION','INCIDENT','INFO','CONSULT','EXECUTION','CASE','DOCUMENT_REVIEW','CATALOG_REVIEW'));

create table catalog_category(
 id uuid primary key default gen_random_uuid(),kind text not null check(kind in ('DISEASE','MEDICINE')),
 name varchar(60) not null,unique(kind,name),unique(kind,id)
);
create table catalog_entry(
 id uuid primary key default gen_random_uuid(),kind text not null check(kind in ('DISEASE','MEDICINE')),
 code varchar(32) not null,unique(kind,code),unique(kind,id)
);
create table catalog_revision(
 id uuid primary key default gen_random_uuid(),kind text not null,entry_id uuid not null,revision integer not null,
 category_id uuid not null,title varchar(120) not null,aliases varchar(240) not null,
 summary varchar(2000) not null,cautions varchar(1000) not null,
 submitted_by uuid not null references account,reviewer_id uuid not null references account,
 grant_id uuid not null references role_grant,expires_at timestamptz not null,
 status text not null default 'IN_REVIEW' check(status in ('IN_REVIEW','RETURNED','APPROVED','PUBLISHED','ARCHIVED','WITHDRAWN')),
 review_reason varchar(1000),change_reason varchar(240),row_version bigint not null default 1,
 created_at timestamptz not null default clock_timestamp(),unique(entry_id,revision),
 foreign key(kind,entry_id) references catalog_entry(kind,id),
 foreign key(kind,category_id) references catalog_category(kind,id),check(submitted_by<>reviewer_id)
);
create unique index catalog_live on catalog_revision(entry_id) where status='PUBLISHED';
create unique index catalog_pending on catalog_revision(entry_id) where status in ('IN_REVIEW','APPROVED');
create index catalog_assignee on catalog_revision(reviewer_id,expires_at) where status='IN_REVIEW';
create table catalog_evidence(
 catalog_id uuid not null references catalog_revision,revision_id uuid not null,build_id uuid not null,chunk_id uuid not null,
 primary key(catalog_id,chunk_id),foreign key(revision_id,chunk_id) references knowledge_chunk(revision_id,id),
 foreign key(revision_id,build_id) references index_build(revision_id,id)
);
create index catalog_build_lookup on catalog_evidence(build_id);
create view catalog_origin as
 select p.title,p.source_key,p.source_id,p.revision,p.revision_id,p.build_id,c.id chunk_id,c.ordinal,c.body,c.source_ranges
 from published_knowledge p join knowledge_chunk c on c.revision_id=p.revision_id
 where p.farm_id is null and p.audience='ALL';
create view catalog_state as
 select r.*,e.code,c.name category,
 exists(select from catalog_evidence b where b.catalog_id=r.id) and
 not exists(select from catalog_evidence b where b.catalog_id=r.id and not exists(
 select from catalog_origin o where o.build_id=b.build_id and o.chunk_id=b.chunk_id)) as valid
 from catalog_revision r join catalog_entry e on e.id=r.entry_id join catalog_category c on c.id=r.category_id;
create view active_catalog_review as
 select r.* from catalog_state r join qualified_reviewer v on v.grant_id=r.grant_id and v.account_id=r.reviewer_id
 where r.status='IN_REVIEW' and r.valid and r.expires_at>statement_timestamp();
create trigger immutable_catalog_evidence before update or delete or truncate on catalog_evidence for each statement execute function reject_audit_edit();
create trigger capture after insert or update on catalog_revision for each row execute function capture_change();
create trigger capture after insert on catalog_entry for each row execute function capture_change();
create or replace view work_state as
select w.*,
 case when status='OPEN' and kind='CATALOG_REVIEW' and not exists(select from active_catalog_review q where q.id=w.source_id) then 'EXPIRED'
      when status='OPEN' and kind='DOCUMENT_REVIEW' and not exists(select from authorized_review q where q.id=w.source_id) then 'EXPIRED'
      when status='OPEN' and kind='CONSULT' and not exists(select from active_consultation q where q.id=w.source_id)
      then 'EXPIRED'
      when status='OPEN' and space='PERSONAL' and due_at<=now() then 'EXPIRED'
      when status='OPEN' and space='FARM' and kind not in ('CONSULT','DOCUMENT_REVIEW') and (
       queue='MANAGER' or (queue='VET' and not exists(select from on_call v where v.farm_id=w.farm_id and v.pen_id=w.pen_id))
       or (assignee is not null and not exists(select from duty_candidate c where c.farm_id=w.farm_id
       and c.account_id=w.assignee and c.pen_id=w.pen_id and c.role=w.role)
       and not (kind='INFO' and exists(select from farm_supervisor m where m.farm_id=w.farm_id and m.account_id=w.assignee))))
      then 'UNASSIGNED' else status end as current_status
from work_item w;
