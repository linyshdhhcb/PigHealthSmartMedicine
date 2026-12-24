-- Model dimensions are versioned per build, never mixed in the same nearest-neighbour query.
alter table chunk_embedding alter column embedding type vector using embedding::vector;
alter table index_build add column dimensions integer check(dimensions between 1 and 16000),
 add column embedding_profile_id uuid;
create function validate_build_vector() returns trigger language plpgsql as $$
begin
 if not exists(select from index_build b where b.id=new.build_id and b.dimensions=vector_dims(new.embedding)
  and b.status='CANDIDATE') then raise exception 'invalid build profile' using errcode='23514'; end if;
 return new;
end $$;
create trigger validate_vector before insert on chunk_embedding for each row execute function validate_build_vector();
create extension if not exists pg_trgm;
create index chunk_keywords on knowledge_chunk using gin(lower(body) gin_trgm_ops);
create index build_revision on index_build(revision_id,generation desc);
create index probe_history on retrieval_probe(build_id,created_at desc);
