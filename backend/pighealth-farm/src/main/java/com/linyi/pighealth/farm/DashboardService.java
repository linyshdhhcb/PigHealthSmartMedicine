package com.linyi.pighealth.farm;

import static com.linyi.pighealth.system.ApiError.*;

import com.linyi.pighealth.system.Access;
import com.linyi.pighealth.system.InboxService;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Types;
import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.*;

@Service
@Transactional(isolation = Isolation.REPEATABLE_READ)
public class DashboardService {
    public record Filter(LocalDate from, LocalDate to, UUID houseId) {}

    private final JdbcTemplate db;
    private final NamedParameterJdbcTemplate named;
    private final Access access;
    private final InboxService inbox;

    DashboardService(JdbcTemplate db, Access access, InboxService inbox) {
        this.db = db;
        this.named = new NamedParameterJdbcTemplate(db);
        this.access = access;
        this.inbox = inbox;
    }

    private Object tasks(UUID farm) {
        return inbox.list(
                farm,
                farm == null ? "platform" : "farm",
                false,
                null,
                new InboxService.Query("PENDING", null, null, 8));
    }

    public Object platform() {
        access.platform();
        return Map.of(
                "tasks",
                tasks(null),
                "farms",
                db.queryForList(
                        "select status,count(*) as total from farm group by status order by"
                                + " status"),
                "jobs",
                db.queryForList(
                        """
                        select state,error_code as "errorCode",count(*) as total from (
                        select distinct on(revision_id) state,error_code from index_job where farm_id is null order by revision_id,attempt desc
                        ) latest group by state,error_code order by state,error_code
                        """));
    }

    static final String INSPECTIONS =
            """
            select t.id,p.name as title,h.name as house,n.name as pen,t.status,
            w.due_at as "dueAt",w.closed_at as "completedAt",
            coalesce(t.status='DONE' and w.closed_at<=w.due_at,false) as timely
            from inspection_task t join inspection_plan p on p.id=t.plan_id
            join work_state w on w.farm_id=t.farm_id and w.kind='INSPECTION' and w.source_id=t.id
            join pen n on n.id=p.pen_id join house h on h.id=n.house_id
            where t.farm_id=:farm and t.status<>'CANCELLED' and w.status<>'CANCELLED'
            and w.due_at>=:start and w.due_at<:end and w.due_at<=:now
            and (cast(:house as uuid) is null or h.id=:house) and (:manager or (w.assignee=:actor and exists(
            select from duty_candidate c where c.account_id=:actor and c.role='WORKER' and c.pen_id=w.pen_id)))
            """;
    static final String INCIDENTS =
            """
            select i.id,i.snapshot->>'house_name' as house,i.snapshot->>'pen_name' as pen,i.snapshot->>'batch_code' as title,
            t.progress as status,i.received_at as "receivedAt",i.first_accepted_at as "acceptedAt",
            extract(epoch from i.first_accepted_at-i.received_at) as seconds
            from readable_incidents(:farm,:actor) t join incident i on i.id=t.id
            where i.duplicate_of_id is null and (cast(:house as uuid) is null or i.house_id=:house)
            """;
    static final String QUEUE =
            INCIDENTS + " and t.progress in ('WAITING','UNASSIGNED','NEEDS_INFO')";
    static final String ACCEPTANCE =
            INCIDENTS + " and i.received_at>=:start and i.received_at<:end and i.received_at<=:now";
    static final String REVIEWS =
            """
            select k.id,k.case_no as title,v.phase as status,d.due as "dueAt",d.due<:now as overdue,
            exists(select from accessible_case a where a.id=k.id and (a.owner_vet_id=:actor or exists(
            select from active_consultation q where q.case_id=a.id and q.invited_vet_id=:actor))) as readable
            from case_phase v join clinical_case k on k.id=v.id
            join lateral(select p.follow_up_due_at as due from care_plan p where p.round_id=v.current_round_id and p.status='FINISHED'
            order by p.revision desc limit 1) d on true
            where k.farm_id=:farm and v.phase='REVIEW'
            and (:manager or exists(select from accessible_case a where a.id=k.id and a.owner_vet_id=:actor))
            and (cast(:house as uuid) is null or exists(select from case_incident l join incident i on i.id=l.incident_id
            where l.case_id=k.id and l.ended_at is null and i.house_id=:house))
            """;

    public Object load(UUID farm, Filter filter, String report, int page) {
        var s = access.farm(farm, false);
        require(page > 0 && page <= 1000000, 422, "INVALID_PAGE");
        ZoneId zone =
                ZoneId.of(
                        db.queryForObject(
                                "select timezone from farm where id=?", String.class, farm));
        OffsetDateTime now =
                db.queryForObject("select statement_timestamp()", OffsetDateTime.class);
        LocalDate today = now.atZoneSameInstant(zone).toLocalDate(),
                to = filter.to() == null ? today : filter.to(),
                from = filter.from() == null ? to.minusDays(6) : filter.from();
        require(
                !from.isAfter(to)
                        && ChronoUnit.DAYS.between(from, to) < 366
                        && from.getYear() >= 1970
                        && to.getYear() < 9999,
                422,
                "INVALID_PERIOD");
        var start = from.atStartOfDay(zone).toOffsetDateTime();
        var end = to.plusDays(1).atStartOfDay(zone).toOffsetDateTime();
        var args =
                new MapSqlParameterSource()
                        .addValue("farm", farm)
                        .addValue("actor", s.user().id())
                        .addValue("manager", s.manager())
                        .addValue("house", filter.houseId(), Types.OTHER)
                        .addValue("start", start)
                        .addValue("end", end)
                        .addValue("now", now);
        var houses =
                named.queryForList(
                        """
                        select h.id,h.code,h.name from house h where h.farm_id=:farm and (:manager or exists(
                        select from pen p join duty_candidate c on c.pen_id=p.id where p.house_id=h.id and c.account_id=:actor)) order by h.code
                        """,
                        args);
        require(
                filter.houseId() == null
                        || houses.stream().anyMatch(h -> filter.houseId().equals(h.get("id"))),
                404,
                "NOT_FOUND");
        var response = new LinkedHashMap<String, Object>();
        response.put("from", from);
        response.put("to", to);
        response.put("timezone", zone.getId());
        response.put("start", start);
        response.put("end", end);
        response.put("asOf", now);
        response.put("houseId", filter.houseId());
        if ("trends".equals(report)) {
            s.manage();
            access.requireWeb(s.user());
            args.addValue("zone", zone.getId()).addValue("first", from).addValue("last", to);
            response.put(
                    "items",
                    named.queryForList(
                            """
                            with days as (select cast(:first as date)+i as day from generate_series(0,cast(:last as date)-cast(:first as date)) i),
                            checks as (select ("dueAt" at time zone :zone)::date as day,count(*) due,count(*) filter(where timely) timely from (
                            %s
                            ) a group by 1),
                            intake as (select ("receivedAt" at time zone :zone)::date as day,count(*) received,count(seconds) accepted,
                            percentile_cont(0.5) within group(order by seconds) median,
                            percentile_cont(0.9) within group(order by seconds) p90 from (
                            %s
                            ) a group by 1),
                            followup as (select ("dueAt" at time zone :zone)::date as day,count(*) reviews,count(*) filter(where overdue) overdue from (
                            %s
                            ) a group by 1)
                            select day,coalesce(due,0) due,coalesce(timely,0) timely,coalesce(received,0) received,
                            coalesce(accepted,0) accepted,round(median::numeric,2) median,round(p90::numeric,2) p90,
                            coalesce(reviews,0) reviews,coalesce(overdue,0) overdue
                            from days left join checks using(day) left join intake using(day) left join followup using(day) order by day
                            """
                                    .formatted(
                                            INSPECTIONS,
                                            ACCEPTANCE,
                                            REVIEWS + " and d.due>=:start and d.due<:end"),
                            args));
            return response;
        }
        if (report != null) {
            String sql =
                    switch (report) {
                        case "inspections" -> INSPECTIONS;
                        case "incidents" -> QUEUE;
                        case "acceptance" -> ACCEPTANCE;
                        case "reviews" -> REVIEWS;
                        case "review-dates" -> {
                            s.manage();
                            access.requireWeb(s.user());
                            yield REVIEWS + " and d.due>=:start and d.due<:end";
                        }
                        default -> throw new IllegalArgumentException();
                    };
            String order =
                    report.equals("incidents") || report.equals("acceptance")
                            ? "\"receivedAt\" desc"
                            : "\"dueAt\"";
            args.addValue("offset", (page - 1) * 20);
            response.put(
                    "total",
                    named.queryForObject("select count(*) from (" + sql + ") x", args, Long.class));
            response.put(
                    "items",
                    named.queryForList(
                            sql + " order by " + order + ",id limit 20 offset :offset", args));
            return response;
        }
        var links = new LinkedHashMap<String, String>();
        String query =
                "?from="
                        + from
                        + "&to="
                        + to
                        + (filter.houseId() == null ? "" : "&houseId=" + filter.houseId());
        for (String name : List.of("inspections", "incidents", "acceptance", "reviews")) {
            links.put(name, "/api/v1/farms/" + farm + "/reports/" + name + query);
        }
        response.put("details", links);
        response.put("houses", houses);
        response.put("tasks", tasks(farm));
        response.put(
                "inspections",
                named.queryForMap(
                        "select count(*) total,count(*) filter(where timely) timely from ("
                                + INSPECTIONS
                                + ") x",
                        args));
        response.put(
                "incidents",
                named.queryForMap(
                        """
                        select count(*) filter(where status in ('WAITING','UNASSIGNED')) total,count(*) filter(where status='UNASSIGNED') unassigned,
                        count(*) filter(where status='NEEDS_INFO') supplements from (
                        """
                                + QUEUE
                                + ") x",
                        args));
        response.put(
                "acceptance",
                named.queryForMap(
                        """
                        select count(seconds) total,count(*) filter(where seconds is null) pending,
                        percentile_cont(0.5) within group(order by seconds) as median from (
                        """
                                + ACCEPTANCE
                                + ") x",
                        args));
        response.put(
                "reviews",
                named.queryForMap(
                        "select count(*) total,count(*) filter(where overdue) overdue from ("
                                + REVIEWS
                                + ") x",
                        args));
        return response;
    }
}
