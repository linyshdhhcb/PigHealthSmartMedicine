create table retrieval_experiment(
 id uuid primary key default gen_random_uuid(),
 farm_id uuid references farm,
 actor uuid not null references account,
 profile_id uuid not null references model_profile,
 build_ids uuid[] not null check(cardinality(build_ids)>0),
 report jsonb not null check(jsonb_typeof(report)='object'),
 created_at timestamptz not null default clock_timestamp()
);
create index experiment_history on retrieval_experiment(farm_id,created_at desc);
create table citation_sample(
 id uuid primary key default gen_random_uuid(),
 experiment_id uuid not null references retrieval_experiment,
 question int not null check(question>=0),
 method text not null check(method in ('BM25','VECTOR','RRF')),
 rank int not null check(rank between 1 and 5),
 chunk_id uuid not null references knowledge_chunk,
 supported boolean not null,
 actor uuid not null references account,
 created_at timestamptz not null default clock_timestamp(),
 unique(experiment_id,question,method,rank,chunk_id)
);
