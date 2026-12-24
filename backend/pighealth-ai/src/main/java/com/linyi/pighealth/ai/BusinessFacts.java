package com.linyi.pighealth.ai;

import static com.linyi.pighealth.system.ApiError.*;

import com.linyi.pighealth.system.Access;
import com.linyi.pighealth.system.ApiError;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

@Service
class BusinessFacts {
    private final JdbcTemplate db;
    private final Access access;

    BusinessFacts(JdbcTemplate db, Access access) {
        this.db = db;
        this.access = access;
    }

    @Transactional
    public Object houses(UUID farm) {
        var u = access.farm(farm, false);
        return db.queryForList(
                """
                select h.id,h.name,h.code from house h where h.farm_id=? and (? or exists(
                select from pen p join duty_candidate a on a.pen_id=p.id where p.house_id=h.id and a.account_id=?)) order by h.code
                """,
                farm,
                u.manager(),
                u.user().id());
    }

    void capture(UUID conversation, UUID message, boolean clinical) {
        int n =
                db.update(
                        clinical
                                ? """
                                insert into business_evidence(message_id,kind,case_version,round_id,incident_ids,facts)
                                select ?,'CASE',k.row_version,k.current_round_id,array_agg(i.id order by i.id),
                                jsonb_build_object('round',phase.round_no,'phase',phase.phase,'reports',count(*),
                                'urgent',count(*) filter(where i.priority='HIGH'),'unknownCount',count(*) filter(where i.count_unknown),
                                'inspectionReports',count(i.record_id),'firstReceived',min(i.received_at),'latestReceived',max(i.received_at),
                                'records',jsonb_agg(jsonb_build_object('affected',i.affected_count,'priority',i.priority,
                                'observed',r.observed_count,'inspection',r.outcome,'received',i.received_at) order by i.received_at,i.id))
                                from ai_conversation v join accessible_case k on k.id=v.case_id and k.owner_vet_id=v.owner_id
                                join case_phase phase on phase.id=k.id and phase.phase<>'CLOSED'
                                join case_incident l on l.case_id=k.id and l.ended_at is null join incident i on i.id=l.incident_id
                                left join inspection_record r on r.id=i.record_id
                                where v.id=? and conversation_allowed(v)
                                group by k.row_version,k.current_round_id,phase.round_no,phase.phase having count(*) between 1 and 100
                                """
                                : """
                                insert into business_evidence(message_id,kind,incident_ids,facts)
                                select ?,'INCIDENT_STATS',coalesce(array_agg(i.id) filter(where i.id is not null),'{}'::uuid[]),
                                jsonb_build_object('days',v.window_days,'from',statement_timestamp()-v.window_days*interval '24 hours',
                                'reports',count(i.id),'waiting',count(*) filter(where i.progress='WAITING'),
                                'unassigned',count(*) filter(where i.progress='UNASSIGNED'),'urgent',count(*) filter(where i.priority='HIGH'),
                                'inCase',count(*) filter(where i.progress='IN_CASE'),'closed',count(*) filter(where i.progress='CLOSED'))
                                from ai_conversation v left join lateral (
                                select * from readable_incidents(v.farm_id,v.owner_id) i where (v.house_id is null or v.house_id=i.house_id)
                                and i.received_at>=statement_timestamp()-v.window_days*interval '24 hours' and i.received_at<statement_timestamp() limit 10001
                                ) i on true where v.id=? and conversation_allowed(v) group by v.window_days having count(i.id)<=10000
                                """,
                        message,
                        conversation);
        require(n == 1, 409, "FACTS_UNAVAILABLE");
    }

    record Evidence(boolean clinical, String json) {}

    Evidence read(UUID message, boolean live) {
        var list =
                db.query(
                        """
                        select b.kind='CASE',jsonb_build_object('asOf',b.as_of,'kind',b.kind,'data',b.facts)::text
                        from readable_facts b where b.message_id=? and (not ? or b.kind<>'CASE' or exists(
                        select from clinical_case k where k.id=b.case_id and k.row_version=b.case_version and k.current_round_id=b.round_id))
                        """,
                        (r, i) -> new Evidence(r.getBoolean(1), r.getString(2)),
                        message,
                        live);
        if (!list.isEmpty()) return list.getFirst();
        require(
                db.queryForList(
                                "select message_id from business_evidence where message_id=?",
                                message)
                        .isEmpty(),
                409,
                "FACTS_CHANGED");
        return null;
    }

    Object citation(UUID message, UUID farm, UUID user) {
        return db
                .queryForList(
                        """
                        select 'D1' as key,b.kind,b.as_of as "asOf",b.case_version as "caseVersion",b.case_id as "caseId",
                        b.facts::text as facts,h.name as house,k.case_no as "caseNo",coalesce(k.row_version<>b.case_version,false) as changed
                        from readable_facts b left join house h on h.id=b.house_id left join clinical_case k on k.id=b.case_id
                        where b.message_id=? and b.farm_id=? and b.owner_id=?
                        """,
                        message,
                        farm,
                        user)
                .stream()
                .findFirst()
                .orElseThrow(() -> new ApiError(404, "NOT_FOUND"));
    }
}
