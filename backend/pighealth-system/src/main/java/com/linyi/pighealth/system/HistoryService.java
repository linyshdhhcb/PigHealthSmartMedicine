package com.linyi.pighealth.system;

import static com.linyi.pighealth.system.ApiError.*;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.*;

@Service
@Transactional
public class HistoryService {
    private final JdbcTemplate db;
    private final Access access;

    HistoryService(JdbcTemplate db, Access access) {
        this.db = db;
        this.access = access;
    }

    public record Filter(
            String actor,
            String action,
            String outcome,
            OffsetDateTime from,
            OffsetDateTime to,
            UUID requestId,
            UUID id,
            UUID cursor,
            Integer limit) {}

    public Object history(UUID farm, Filter filter) {
        if (farm == null) access.platform();
        else access.farm(farm, false).manage();
        int limit = filter.limit() == null ? 20 : filter.limit();
        require(limit > 0 && limit <= 100, 400, "INVALID_REQUEST");
        var sql =
                new StringBuilder(
                        """
                        select e.id,coalesce(a.login_norm,'—') as login,e.action,e.subject,e.reason,e.outcome,
                        e.happened_at as "happenedAt",e.request_id as "requestId",
                        (select jsonb_agg(jsonb_build_object('entity',c.entity,'before',c.before_state,'after',c.after_state)
                           order by c.seq)::text from audit_change c where c.request_id=e.request_id
                           and c.farm_id is not distinct from e.farm_id) as changes
                        from audit_event e left join account a on e.actor=a.id
                        where e.farm_id is not distinct from ?::uuid
                        """);
        List<Object> args = predicates(sql, farm, filter);
        if (filter.cursor() != null) {
            sql.append(
                    " and (e.happened_at,e.id)<(select happened_at,id from audit_event where id=?"
                            + " and farm_id is not distinct from ?::uuid)");
            args.add(filter.cursor());
            args.add(farm);
        }
        sql.append(" order by e.happened_at desc,e.id desc limit ?");
        args.add(limit + 1);
        var rows = db.queryForList(sql.toString(), args.toArray());
        for (var row : rows) {
            row.put("reason", safeReason((String) row.get("reason")));
        }
        return page(rows, limit);
    }

    static String safeReason(String reason) {
        if (reason != null
                && reason.matches(
                        "(?is).*(password|token|secret|bearer|密码|口令|邀请码|验证码|[A-Za-z0-9_-]{32,}).*"))
            return "[已隐藏]";
        return reason;
    }

    static Object page(List<Map<String, Object>> rows, int limit) {
        boolean more = rows.size() > limit;
        if (more) rows.removeLast();
        Map<String, Object> result = new HashMap<>();
        result.put("items", rows);
        result.put("hasMore", more);
        result.put("nextCursor", more ? rows.getLast().get("id") : null);
        return result;
    }

    public List<Map<String, Object>> summary(Filter filter) {
        access.platform();
        var sql =
                new StringBuilder(
                        "select (e.happened_at at time zone 'UTC')::date as day,e.outcome,count(*)"
                            + " total from audit_event e left join account a on a.id=e.actor where"
                            + " e.farm_id is not distinct from ?::uuid");
        var args = predicates(sql, null, filter);
        return db.queryForList(sql + " group by 1,2 order by 1,2", args.toArray());
    }

    private List<Object> predicates(StringBuilder sql, UUID farm, Filter filter) {
        List<Object> args = new ArrayList<>();
        args.add(farm);
        if (filter.id() != null) {
            sql.append(" and e.id=?");
            args.add(filter.id());
        }
        if (filter.actor() != null) {
            sql.append(" and a.login_norm=?");
            args.add(filter.actor());
        }
        if (filter.action() != null) {
            sql.append(" and position(lower(?) in lower(e.action))>0");
            args.add(filter.action());
        }
        if (filter.outcome() != null) {
            sql.append(" and e.outcome=?");
            args.add(filter.outcome());
        }
        if (filter.from() != null) {
            sql.append(" and e.happened_at>=?");
            args.add(filter.from());
        }
        if (filter.to() != null) {
            sql.append(" and e.happened_at<?");
            args.add(filter.to());
        }
        if (filter.requestId() != null) {
            sql.append(" and e.request_id=?");
            args.add(filter.requestId());
        }
        return args;
    }
}
