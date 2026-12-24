-- Reconstruct position history from immutable entries, including historic corrections.
-- Never invent a sequence for legacy rows whose order or running balance is ambiguous.
do $$
begin
 if exists(
  select from (
   select e.happened_at,l.delta,l.resulting_count,
    lag(e.happened_at) over pos as previous_at,lag(l.resulting_count,1,0) over pos as previous_count
   from stock_entry l join stock_event e on e.id=l.event_id
   window pos as (partition by l.farm_id,l.batch_id,l.pen_id order by e.happened_at)
  ) x where previous_at=happened_at or previous_count::bigint+delta<>resulting_count
 ) then raise exception 'Ambiguous stock history. Reconcile ledger before upgrading.'; end if;
end $$;

create index stock_event_timeline on stock_event(farm_id,happened_at desc,id desc);

-- All application writes hold the farm lock. Reject a clock rollback instead of
-- silently backdating a new movement into a previously confirmed interval.
create function check_stock_time() returns trigger language plpgsql as $$
declare latest timestamptz;
begin
 select max(happened_at) into latest from stock_event where farm_id=new.farm_id;
 if new.happened_at<latest then raise exception 'Stock clock moved backwards' using errcode='23514'; end if;
 if new.happened_at=latest then new.happened_at:=latest+interval '1 microsecond'; end if;
 return new;
end $$;
create trigger stock_chronology before insert on stock_event for each row execute function check_stock_time();

create view stock_interval as
select l.*,e.happened_at as from_at,
 lead(e.happened_at) over pos as to_at,lead(l.event_id) over pos as next_event_id
from stock_entry l join stock_event e on e.farm_id=l.farm_id and e.id=l.event_id
window pos as (partition by l.farm_id,l.batch_id,l.pen_id order by e.happened_at);

create view batch_location as select * from stock_interval where resulting_count>0;
