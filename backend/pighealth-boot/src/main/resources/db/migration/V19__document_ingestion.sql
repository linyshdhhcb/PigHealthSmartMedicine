-- A non-null generated scope key makes composite foreign keys enforce public/private isolation.
create table knowledge_base(
 id uuid primary key default gen_random_uuid(),farm_id uuid references farm,
 scope_key text generated always as (coalesce(farm_id::text,'PUBLIC')) stored,
 code varchar(32) not null,title varchar(120) not null,audience text not null check(audience in ('ALL','VET')),
 created_by uuid not null references account,created_at timestamptz not null default now(),
 unique(scope_key,code),unique(scope_key,id)
);
create table knowledge_file(
 id uuid primary key,farm_id uuid references farm,owner_id uuid not null references account,
 scope_key text generated always as (coalesce(farm_id::text,'PUBLIC')) stored,
 digest text not null,size_bytes int not null check(size_bytes between 1 and 8388608),
 extension text not null,created_at timestamptz not null default now(),unique(scope_key,id)
);
create table knowledge_source(
 id uuid primary key default gen_random_uuid(),farm_id uuid references farm,
 scope_key text generated always as (coalesce(farm_id::text,'PUBLIC')) stored,
 base_id uuid not null,source_key varchar(120) not null,
 foreign key(scope_key,base_id) references knowledge_base(scope_key,id),
 unique(base_id,source_key),unique(scope_key,id)
);
create table document_revision(
 id uuid primary key default gen_random_uuid(),farm_id uuid references farm,
 scope_key text generated always as (coalesce(farm_id::text,'PUBLIC')) stored,
 source_id uuid not null,revision int not null check(revision>0),title varchar(160) not null,
 original_file_id uuid not null,content_digest text not null,extraction_profile text not null,
 submitted_by uuid not null references account,status text not null default 'PROCESSING',
 created_at timestamptz not null default now(),row_version bigint not null default 1,
 unique(source_id,revision),unique(source_id,content_digest,extraction_profile),unique(scope_key,id),
 foreign key(scope_key,source_id) references knowledge_source(scope_key,id),
 foreign key(scope_key,original_file_id) references knowledge_file(scope_key,id)
);
create table index_job(
 id uuid primary key default gen_random_uuid(),farm_id uuid references farm,
 scope_key text generated always as (coalesce(farm_id::text,'PUBLIC')) stored,
 revision_id uuid not null,attempt int not null default 1,state text not null default 'QUEUED',
 stage text not null default 'REGISTERED',lease_until timestamptz,worker_id uuid,
 next_run_at timestamptz not null default now(),error_code text,created_at timestamptz not null default now(),
 finished_at timestamptz,row_version bigint not null default 1,
 foreign key(scope_key,revision_id) references document_revision(scope_key,id),
 unique(revision_id,attempt),unique(revision_id,id),
 check(state in ('QUEUED','RUNNING','FAILED','SUCCEEDED'))
);
create index ready_jobs on index_job(state,next_run_at,id);
create index abandoned_jobs on index_job(lease_until) where state='RUNNING';
create unique index active_job on index_job(revision_id) where state in ('QUEUED','RUNNING');
create table document_artifact(
 revision_id uuid primary key,job_id uuid not null,markdown text not null,report jsonb not null,
 manifest jsonb not null,report_digest text not null,created_at timestamptz not null default now(),
 foreign key(revision_id,job_id) references index_job(revision_id,id)
);
create table knowledge_chunk(
 id uuid primary key default gen_random_uuid(),revision_id uuid not null references document_artifact,
 ordinal int not null,upstream_chunk_id text not null,kind text not null,heading_path jsonb not null,
 body text not null,embedding_input text not null,input_digest text not null,source_ranges jsonb not null,
 estimated_tokens integer not null,unique(revision_id,ordinal)
);
create trigger immutable_artifact before update or delete or truncate on document_artifact for each statement execute function reject_audit_edit();
create trigger immutable_chunks before update or delete or truncate on knowledge_chunk for each statement execute function reject_audit_edit();
do $$ declare tbl text;
begin
 foreach tbl in array array['knowledge_base','knowledge_file','knowledge_source','document_revision','index_job'] loop
 execute format('create trigger capture after insert or update on %I for each row execute function capture_change()',tbl);
 end loop;
end $$;
