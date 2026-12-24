package com.linyi.pighealth.health;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

@Service
public class InspectionDispatch {
    private final JdbcTemplate db;

    InspectionDispatch(JdbcTemplate db) {
        this.db = db;
    }

    @Scheduled(fixedDelayString = "${pighealth.inspection.interval-ms:30000}", initialDelay = 5000)
    @Transactional
    public void tick() {
        var farms =
                db.queryForList(
                        """
                        select id from farm where status='ACTIVE' and exists(
                            select from inspection_plan where farm_id=farm.id and status='ACTIVE' and next_at<=now())
                        order by id limit 50 for update skip locked
                        """,
                        UUID.class);
        for (UUID farm : farms) dispatch(farm);
    }

    // Called under the same farm lock as plan changes and stock movements.
    void dispatch(UUID farm) {
        var plans =
                db.queryForList(
                        """
                        select id from inspection_plan where farm_id=? and status='ACTIVE' and next_at<=now()
                        order by next_at,id limit 100 for update
                        """,
                        UUID.class,
                        farm);
        for (UUID id : plans) {
            db.update(
                    """
                    with issued as (
                      insert into inspection_task(farm_id,plan_id,slot_start,location_version,status)
                      select p.farm_id,p.id,p.next_at,coalesce(b.location_version,0),
                             case when b.batch_id is null then 'MOVED' else 'PENDING' end
                      from inspection_plan p left join health_position b on b.farm_id=p.farm_id
                        and b.batch_id=p.batch_id and b.pen_id=p.pen_id where p.id=?
                      on conflict(plan_id,slot_start) do nothing returning *
                    )
                    insert into work_item(space,farm_id,kind,source_id,title,assignee,queue,pen_id,role,due_at)
                    select 'FARM',t.farm_id,'INSPECTION',t.id,'巡检 · '||p.name,c.account_id,
                           case when c.account_id is null then 'MANAGER' end,p.pen_id,'WORKER',
                           t.slot_start+make_interval(mins=>p.deadline_minutes)
                    from issued t join inspection_plan p on p.id=t.plan_id
                    left join duty_candidate c on c.member_id=p.member_id and c.pen_id=p.pen_id
                       and c.role='WORKER' and t.status='PENDING'
                    """,
                    id);
            db.update(
                    """
                    update inspection_plan set status=case when cadence_days=0 then 'FINISHED' else 'ACTIVE' end,
                     next_at=case when cadence_days>0 then
                      ((next_at at time zone timezone)+make_interval(days=>cadence_days)) at time zone timezone end
                     where id=?
                    """,
                    id);
        }
    }
}
