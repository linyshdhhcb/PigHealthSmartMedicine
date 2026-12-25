alter table inspection_plan add column previous_id uuid,
 add column series_id uuid,
 add column revision integer not null default 1,
 add column revision_reason varchar(240),
 add column revised_by uuid references account,
 add column revised_at timestamptz,
 add foreign key(farm_id,previous_id) references inspection_plan(farm_id,id),
 add foreign key(farm_id,series_id) references inspection_plan(farm_id,id),
 add unique(previous_id),
 add check((revision=1 and num_nonnulls(previous_id,series_id,revision_reason,revised_by,revised_at)=0)
 or (revision>1 and num_nonnulls(previous_id,series_id,revision_reason,revised_by,revised_at)=5 and previous_id<>id and series_id<>id));
create unique index inspection_revision on inspection_plan(coalesce(series_id,id),revision);
create unique index inspection_current on inspection_plan(coalesce(series_id,id)) where status<>'FINISHED';

alter function audit_entity_fields(text,jsonb) rename to audit_stock_review_fields;
create function audit_entity_fields(entity_name text,data jsonb) returns jsonb language sql immutable as $$
 select audit_stock_review_fields(entity_name,data) || case when entity_name='inspection_plan' then
 jsonb_build_object('previous_id',data->'previous_id','series_id',data->'series_id','revision',data->'revision',
 'member_id',data->'member_id','cadence_days',data->'cadence_days','deadline_minutes',data->'deadline_minutes',
 'revised_by',data->'revised_by') else '{}'::jsonb end
$$;
