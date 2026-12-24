alter table document_revision add unique(source_id,id);
alter table knowledge_source add column visibility_epoch bigint not null default 1;
alter table knowledge_chunk add unique(revision_id,id);
alter table work_item drop constraint work_item_kind_check,
 add check(kind in ('INVITATION','HANDOVER','REVIEW','DUTY','INSPECTION','INCIDENT','INFO','CONSULT','EXECUTION','CASE','DOCUMENT_REVIEW'));

create view qualified_reviewer as
select g.id grant_id,g.farm_id,m.account_id,a.login_norm
from role_grant g join membership m on m.id=g.membership_id and m.farm_id=g.farm_id
join account a on a.id=m.account_id join farm f on f.id=g.farm_id
where g.role='VET' and g.revoked_at is null and (g.valid_to is null or g.valid_to>statement_timestamp())
 and a.enabled and f.status='ACTIVE' and m.status='ACTIVE';

create view review_snapshot as
select r.id revision_id,r.source_id,r.farm_id,r.submitted_by,r.status,r.row_version,r.title,r.revision,
 s.base_id,s.source_key,s.visibility_epoch,b.audience,r.original_file_id,f.extension,
 r.content_digest,d.report_digest,encode(sha256(convert_to(d.manifest::text,'UTF8')),'hex') manifest_digest
from document_revision r join knowledge_source s on s.id=r.source_id join knowledge_base b on b.id=s.base_id
join document_artifact d on d.revision_id=r.id join knowledge_file f on f.id=r.original_file_id;

create table review_assignment(
 id uuid primary key default gen_random_uuid(),farm_id uuid references farm,
 scope_key text generated always as (coalesce(farm_id::text,'PUBLIC')) stored,
 revision_id uuid not null,reviewer_id uuid not null references account,grant_id uuid not null references role_grant,
 assigned_by uuid not null references account,expires_at timestamptz not null,revoked_at timestamptz,
 assigned_at timestamptz not null default clock_timestamp(),audience text not null,
 report_digest text not null,manifest_digest text not null,
 check(reviewer_id<>assigned_by),foreign key(scope_key,revision_id) references document_revision(scope_key,id),
 unique(revision_id,id)
);
create unique index current_assignment on review_assignment(revision_id) where revoked_at is null;
create index reviewer_tasks on review_assignment(reviewer_id,expires_at) where revoked_at is null;

create table document_review(
 id uuid primary key default gen_random_uuid(),assignment_id uuid not null unique,
 revision_id uuid not null,decision text not null check(decision in ('APPROVE','RETURN')),
 reason varchar(1000) not null,decided_at timestamptz not null default clock_timestamp(),
 foreign key(revision_id,assignment_id) references review_assignment(revision_id,id),
 unique(revision_id,id)
);
create view authorized_review as
 select q.*,s.title,s.source_key,s.revision,s.original_file_id,s.extension,s.content_digest
 from review_assignment q join review_snapshot s on s.revision_id=q.revision_id
 join qualified_reviewer v on v.grant_id=q.grant_id and v.account_id=q.reviewer_id
 where q.revoked_at is null and q.expires_at>statement_timestamp()
 and (q.farm_id is null or q.farm_id=v.farm_id) and q.reviewer_id<>s.submitted_by
 and s.audience=q.audience and q.report_digest=s.report_digest and q.manifest_digest=s.manifest_digest
 and s.status='IN_REVIEW' and not exists(select from document_review d where d.assignment_id=q.id);

create table index_build(
 id uuid primary key default gen_random_uuid(),source_id uuid not null,revision_id uuid not null,
 review_id uuid not null,generation int not null,profile text not null,expected_count int not null check(expected_count>0),
 status text not null check(status in ('CANDIDATE','PASSED','FAILED')),validated_at timestamptz,
 created_by uuid not null references account,created_at timestamptz not null default clock_timestamp(),
 foreign key(source_id,revision_id) references document_revision(source_id,id),
 foreign key(revision_id,review_id) references document_review(revision_id,id),
 unique(source_id,generation),unique(source_id,revision_id,id),unique(revision_id,id)
);
create table chunk_embedding(
 build_id uuid not null,revision_id uuid not null,chunk_id uuid not null,
 embedding vector(384) not null check(vector_norm(embedding)>0),
 primary key(build_id,chunk_id),foreign key(revision_id,build_id) references index_build(revision_id,id),
 foreign key(revision_id,chunk_id) references knowledge_chunk(revision_id,id)
);
create table retrieval_probe(
 id uuid primary key default gen_random_uuid(),build_id uuid not null references index_build,
 actor_id uuid not null references account,query_text varchar(240) not null,expected_ordinal int not null,
 matches jsonb not null,passed boolean not null,created_at timestamptz not null default clock_timestamp()
);
create table active_publication(
 source_id uuid primary key,revision_id uuid not null,build_id uuid not null,
 published_at timestamptz not null default clock_timestamp(),published_by uuid not null references account,
 foreign key(source_id,revision_id,build_id) references index_build(source_id,revision_id,id)
);
create table publication_event(
 id uuid primary key default gen_random_uuid(),source_id uuid not null,revision_id uuid not null,
 old_build_id uuid references index_build,new_build_id uuid references index_build,
 action text not null check(action in ('PUBLISH','ROLLBACK','WITHDRAW','WITHDRAW_SOURCE')),
 actor_id uuid not null references account,reason varchar(240) not null,created_at timestamptz not null default clock_timestamp(),
 foreign key(source_id,revision_id) references document_revision(source_id,id)
);
create index publication_timeline on publication_event(source_id,created_at desc);
create view published_knowledge as
 select s.*,p.build_id,p.published_at from active_publication p join review_snapshot s on s.revision_id=p.revision_id
 join index_build b on b.id=p.build_id join document_review d on d.id=b.review_id
 join review_assignment q on q.id=d.assignment_id
 where s.status='PUBLISHED' and b.status='PASSED' and d.decision='APPROVE'
 and q.audience=s.audience and q.manifest_digest=s.manifest_digest and q.report_digest=s.report_digest;
do $$ declare tbl text;
begin
 foreach tbl in array array['document_review','retrieval_probe','publication_event','chunk_embedding'] loop
 execute format('create trigger immutable_history before update or delete or truncate on %I for each statement execute function reject_audit_edit()',tbl);
 end loop;
end $$;
create trigger capture after insert or update on review_assignment for each row execute function capture_change();
