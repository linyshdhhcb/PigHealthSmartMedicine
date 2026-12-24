-- Each revision starts a new transfer history at the last verified location.
create function prevention_positions(target_key uuid, vet_key uuid)
returns table(pen_id uuid) language sql stable as $$
 with recursive reach(farm,batch,location,at_time) as (
  select t.farm_id,t.batch_id,t.pen_id,r.created_at
  from prevention_state t join prevention_revision r on r.target_id=t.id and r.revision=t.revision
  where t.id=target_key and t.owner_vet_id=vet_key and t.vet_ok and t.status in ('READY','ASSIGNED','HOLD')
  union
  select r.farm,r.batch,d.pen_id,e.happened_at
  from reach r join stock_entry s on s.farm_id=r.farm and s.batch_id=r.batch and s.pen_id=r.location and s.delta<0
  join stock_event e on e.id=s.event_id and e.type='TRANSFER' and e.happened_at>r.at_time
  join stock_entry d on d.farm_id=r.farm and d.event_id=e.id and d.batch_id=r.batch and d.delta>0
 )
 select distinct r.location from reach r
 join prevention_target t on t.id=target_key
 join health_position h on h.farm_id=r.farm and h.batch_id=r.batch and h.pen_id=r.location
 join duty_candidate c on c.farm_id=r.farm and c.pen_id=r.location and c.role='VET' and c.account_id=vet_key
 where h.head_count>=t.target_count-t.completed and not exists(
  select from prevention_target other where other.plan_id=t.plan_id and other.id<>t.id and other.pen_id=r.location)
$$;
