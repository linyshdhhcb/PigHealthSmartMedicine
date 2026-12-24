create index case_latest_confirmation on case_note(round_id,created_at desc,id desc) where kind='CONFIRMATION';

create or replace view rx_state as
select r.*,case
 when not case_ok then 'CASE_CHANGED'
 when confirmation_id is distinct from (select n.id from case_note n where n.round_id=r.round_id and n.kind='CONFIRMATION' order by n.created_at desc,n.id desc limit 1) then 'CONFIRMATION_CHANGED'
 when valid_until<=statement_timestamp() then 'EXPIRED'
 when not position_ok then 'POSITION_CHANGED'
 when not medicines_ok then 'MEDICINE_CHANGED'
 when not worker_ok then 'WORKER_REQUIRED'
 when not reviewer_ok then 'REVIEWER_REQUIRED'
 end as blocked
from rx_scope r;
