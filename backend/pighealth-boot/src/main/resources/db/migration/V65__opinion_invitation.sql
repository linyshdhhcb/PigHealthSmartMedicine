-- Older opinions may have several plausible invitations. Leave them unbound.
alter table consultation add unique(farm_id,case_id,invited_vet_id,id);
alter table case_note add column consultation_id uuid,
 add foreign key(farm_id,case_id,author_id,consultation_id)
 references consultation(farm_id,case_id,invited_vet_id,id),
 add constraint opinion_invitation_required check((kind='OPINION')=(consultation_id is not null)) not valid;
alter function audit_entity_fields(text,jsonb) rename to audit_inspection_fields;
create function audit_entity_fields(entity_name text,data jsonb) returns jsonb language sql immutable as $$
 select audit_inspection_fields(entity_name,data) || case when entity_name='case_note' and data->>'kind'='OPINION'
 then jsonb_build_object('consultation_id',data->'consultation_id') else '{}'::jsonb end
$$;
