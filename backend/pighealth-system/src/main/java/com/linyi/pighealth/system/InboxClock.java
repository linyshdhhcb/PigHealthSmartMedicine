package com.linyi.pighealth.system;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@EnableScheduling
public class InboxClock {
    private final JdbcTemplate db;

    InboxClock(JdbcTemplate db) {
        this.db = db;
    }

    // Leave overdue duties open. A failed transaction leaves the round eligible on the next tick.
    @Scheduled(fixedDelayString = "${pighealth.inbox.interval-ms:60000}", initialDelay = 10000)
    @Transactional
    public void tick() {
        db.update(
                """
                update work_item set assignee=null,queue='MANAGER',round_no=round_no+1,row_version=row_version+1
                where id in (select id from work_state where current_status='UNASSIGNED' and (assignee is not null or queue='VET')
                    order by due_at,id limit 200 for update skip locked)
                """);
        db.update(
                """
                with expired as (
                update work_item set status='EXPIRED',closed_at=now(),row_version=row_version+1
                where id in (select id from work_item where status='OPEN' and ((kind='CATALOG_REVIEW' and not exists(select from active_catalog_review a where a.id=work_item.source_id))
                             or (kind='DOCUMENT_REVIEW' and not exists(select from authorized_review a where a.id=work_item.source_id)) or (space<>'FARM' and due_at<=now()) or (kind='CONSULT' and not exists(select from active_consultation q where q.id=work_item.source_id)))
                             order by due_at,id limit 200 for update skip locked)
                returning kind,source_id,farm_id
                )
                insert into notification(work_id,recipient,event,round_no)
                select w.id,k.owner_vet_id,'CONSULT_ENDED_'||q.id,w.round_no
                from expired e join consultation q on e.kind='CONSULT' and e.source_id=q.id and e.farm_id=q.farm_id
                join accessible_case k on k.id=q.case_id and k.farm_id=q.farm_id
                join work_item w on w.farm_id=k.farm_id and w.kind='CASE' and w.source_id=k.id
                where q.revoked_at is null and w.status='OPEN' and w.assignee=k.owner_vet_id
                on conflict do nothing
                """);
        db.queryForList(
                """
                with due as (
                    select w.id from work_item w join farm f on f.id=w.farm_id
                    where f.status='ACTIVE' and w.status='OPEN' and w.space='FARM' and w.due_at<=now()
                    and w.reminded_round<w.round_no order by w.due_at,w.id limit 200 for update of w skip locked
                ), marked as (
                    update work_item set reminded_round=round_no where id in (select id from due) returning work_item.*
                )
                select deliver_work(m::work_item,'OVERDUE') from marked m
                """);
    }
}
