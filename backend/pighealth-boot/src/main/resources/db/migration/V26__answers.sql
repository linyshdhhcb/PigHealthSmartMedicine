create table ai_conversation(
 id uuid primary key default gen_random_uuid(),farm_id uuid not null references farm,owner_id uuid not null references account,
 title varchar(120) not null,public_only boolean not null,created_at timestamptz not null default clock_timestamp(),
 updated_at timestamptz not null default clock_timestamp()
);
create index conversation_history on ai_conversation(farm_id,owner_id,updated_at desc,id);
create table ai_message(
 id uuid primary key default gen_random_uuid(),conversation_id uuid not null references ai_conversation,
 sequence_no int not null,role text not null check(role in ('USER','ASSISTANT')),body text,reply_to uuid,
 created_at timestamptz not null default clock_timestamp(),unique(conversation_id,sequence_no),unique(conversation_id,id),
 foreign key(conversation_id,reply_to) references ai_message(conversation_id,id),
 check((role='USER' and body is not null and reply_to is null) or (role='ASSISTANT' and reply_to is not null))
);
create table answer_run(
 id uuid primary key default gen_random_uuid(),conversation_id uuid not null,message_id uuid not null unique,
 foreign key(conversation_id,message_id) references ai_message(conversation_id,id),
 session_id uuid not null references device_session,context_epoch bigint not null,trace_id uuid not null,
 prompt_version text not null default 'evidence-v1',
 chat_id uuid references model_profile,embedding_id uuid references model_profile,rerank_id uuid references model_profile,
 status text not null default 'QUEUED' check(status in ('QUEUED','RUNNING','COMPLETED','REFUSED','CANCELLED','FAILED')),
 warnings jsonb not null default '[]',error_code text,created_at timestamptz not null default clock_timestamp(),
 started_at timestamptz,finished_at timestamptz
);
create index queued_answers on answer_run(created_at,id) where status='QUEUED';
create unique index active_answer on answer_run(conversation_id) where status in ('QUEUED','RUNNING');
create table message_citation(
 message_id uuid not null references ai_message,key text not null,revision_id uuid not null,build_id uuid not null,
 chunk_id uuid not null,primary key(message_id,key),
 foreign key(revision_id,build_id) references index_build(revision_id,id),
 foreign key(revision_id,chunk_id) references knowledge_chunk(revision_id,id)
);
create index cited_revision on message_citation(revision_id,message_id);
create trigger immutable_citation before update or delete or truncate on message_citation for each statement execute function reject_audit_edit();
-- Body and locator are immutable in knowledge_chunk. Keep one copy, enforce current access at each read.
create function visible_citations(p_session uuid,p_account uuid,p_farm uuid,p_context bigint,p_message uuid)
returns table(key text,title text,revision int,revision_id uuid,build_id uuid,chunk_id uuid,ordinal int,body text,ranges text,archived boolean)
language sql stable as $$
 select k.key,d.title::text,d.revision::int,d.revision_id,k.build_id,k.chunk_id,c.ordinal,c.body,c.source_ranges::text,
 not exists(select from active_publication a where a.build_id=k.build_id)
 from knowledge_reader(p_session,p_account,p_farm,p_context) u
 join ai_conversation v on v.owner_id=p_account and v.farm_id=p_farm
 join ai_message m on m.conversation_id=v.id and m.id=p_message
 join message_citation k on k.message_id=m.id
 join review_snapshot d on d.revision_id=k.revision_id
 join knowledge_chunk c on c.id=k.chunk_id
 where (d.farm_id is null or (not v.public_only and d.farm_id=p_farm))
 and (d.audience='ALL' or u.is_vet) and d.status in ('PUBLISHED','ARCHIVED')
$$;
