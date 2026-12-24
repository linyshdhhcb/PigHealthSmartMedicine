create or replace view work_state as
select w.*,
 case when status='OPEN' and kind='DOCUMENT_REVIEW' and not exists(select from authorized_review q where q.id=w.source_id) then 'EXPIRED'
      when status='OPEN' and kind='CONSULT' and not exists(select from active_consultation q where q.id=w.source_id)
      then 'EXPIRED'
      when status='OPEN' and space='PERSONAL' and due_at<=now() then 'EXPIRED'
      when status='OPEN' and space='FARM' and kind not in ('CONSULT','DOCUMENT_REVIEW') and (
       queue='MANAGER' or (queue='VET' and not exists(select from on_call v where v.farm_id=w.farm_id and v.pen_id=w.pen_id))
       or (assignee is not null and not exists(select from duty_candidate c where c.farm_id=w.farm_id
       and c.account_id=w.assignee and c.pen_id=w.pen_id and c.role=w.role)
       and not (kind='INFO' and exists(select from farm_supervisor m where m.farm_id=w.farm_id and m.account_id=w.assignee))))
      then 'UNASSIGNED' else status end as current_status
from work_item w;
