create table export_object(
 id uuid primary key default gen_random_uuid(),
 export_id uuid not null references report_export,
 published boolean not null default false,
 created_at timestamptz not null default clock_timestamp()
);
create unique index published_export on export_object(export_id) where published;
create index export_object_age on export_object(created_at);
insert into export_object(id,export_id,published)
select id,id,true from report_export where generated_at is not null and cleaned_at is null;
