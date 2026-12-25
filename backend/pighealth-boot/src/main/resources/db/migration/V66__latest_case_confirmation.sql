-- One authoritative confirmation per case round. Match the ordering used
-- by prescription checks, including when timestamps are identical.
create or replace view current_confirmation as
 select n.id,n.farm_id,n.case_id,n.round_id,n.kind,n.author_id,n.body,n.created_at
 from case_note n join clinical_case k on k.id=n.case_id and k.farm_id=n.farm_id
 where n.kind='CONFIRMATION' and n.author_id=k.owner_vet_id and n.round_id=k.current_round_id
 and not exists(select from case_handover h where h.case_id=n.case_id and h.changed_at>=n.created_at)
 and n.id=(select c.id from case_note c where c.round_id=n.round_id and c.kind='CONFIRMATION'
           order by c.created_at desc,c.id desc limit 1);
