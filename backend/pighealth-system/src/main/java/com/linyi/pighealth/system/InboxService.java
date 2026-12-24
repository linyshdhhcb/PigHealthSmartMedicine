package com.linyi.pighealth.system;

import static com.linyi.pighealth.system.ApiError.*;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.*;

@Service
@Transactional
public class InboxService {
    private final Access access;
    private final JdbcTemplate db;

    InboxService(Access access, JdbcTemplate db) {
        this.access = access;
        this.db = db;
    }

    record Viewer(Access.User user, UUID farm, String space, boolean manager) {}

    public record Query(String status, OffsetDateTime dueBefore, UUID cursor, Integer limit) {}

    public record Duty(
            String title,
            UUID memberId,
            UUID penId,
            String role,
            String priority,
            OffsetDateTime dueAt,
            String reason) {}

    private Viewer viewer(UUID farm, String space, boolean write) {
        if (farm != null) {
            var scope = access.farm(farm, write);
            return new Viewer(scope.user(), farm, "FARM", scope.manager());
        }
        if ("platform".equals(space)) return new Viewer(access.platform(), null, "PLATFORM", false);
        return new Viewer(access.user(), null, "PERSONAL", false);
    }

    // Every read including deep links and badges re-evaluates the current grant.
    private String visible(Viewer v, boolean notifications, List<Object> args) {
        StringBuilder sql =
                new StringBuilder(
                        " from work_state w left join account a on w.assignee=a.id left join pen p"
                                + " on p.id=w.pen_id ");
        if (notifications) {
            sql.append(
                    "join notification n on n.work_id=w.id and n.recipient=? and"
                            + " n.round_no=w.round_no ");
            args.add(v.user().id());
        }
        sql.append("where w.space=? and w.farm_id is not distinct from ?::uuid ");
        args.add(v.space());
        args.add(v.farm());
        if (!v.manager() && !v.space().equals("PLATFORM")) {
            sql.append("and (");
            sql.append(
                    "(w.assignee=? or (w.queue='VET' and exists(select from on_call v where"
                            + " v.farm_id=w.farm_id and v.pen_id=w.pen_id and v.account_id=?))) ");
            args.add(v.user().id());
            args.add(v.user().id());
            if (v.farm() != null)
                sql.append(
                        """
                        and exists(select from duty_candidate c where c.farm_id=w.farm_id and c.pen_id=w.pen_id
                          and c.role=w.role and c.account_id=?)
                        """);
            if (v.farm() != null) args.add(v.user().id());
            if (v.farm() != null)
                sql.append(
                        " or (w.kind='DOCUMENT_REVIEW' and w.assignee=? and exists(select from"
                            + " authorized_review q where q.id=w.source_id and"
                            + " q.reviewer_id=w.assignee)) ");
            if (v.farm() != null) args.add(v.user().id());
            if (v.farm() != null)
                sql.append(
                        " or (w.kind='CONSULT' and w.assignee=? and exists(select from"
                                + " active_consultation q where q.id=w.source_id and"
                                + " q.invited_vet_id=w.assignee)) ");
            if (v.farm() != null) args.add(v.user().id());
            if (notifications)
                sql.append(
                        """
                        or (w.kind='INCIDENT' and n.event like 'TRIAGE_%' and exists(
                        select from incident i join duty_candidate c on i.farm_id=c.farm_id and i.pen_id=c.pen_id and i.reporter=c.account_id
                        where i.id=w.source_id and i.reporter=n.recipient))
                        """);
            sql.append(") ");
        }
        return sql.toString();
    }

    public Object counts(UUID farm, String space) {
        Viewer v = viewer(farm, space, false);
        List<Object> args = new ArrayList<>();
        String tasks = visible(v, false, args), notices = visible(v, true, args);
        return db.queryForMap(
                "select (select count(*)"
                        + tasks
                        + " and w.current_status in ('OPEN','UNASSIGNED')) as pending, (select"
                        + " count(*)"
                        + notices
                        + " and n.read_at is null) as unread",
                args.toArray());
    }

    public Object list(UUID farm, String space, boolean messages, UUID id, Query query) {
        var v = viewer(farm, space, false);
        var args = new ArrayList<Object>();
        String alias = messages ? "n" : "w";
        String extra = messages ? "n.read_at as \"readAt\",n.event," : "";
        String sql =
                "select "
                        + alias
                        + ".id,"
                        + alias
                        + ".created_at as \"createdAt\","
                        + extra
                        + """
                        w.id as "workId",w.kind,w.title,w.source_id as "sourceId",w.due_at as "dueAt",
                        w.row_version as "rowVersion",w.priority,w.round_no as round,w.current_status as status,
                        w.closed_at as "closedAt",w.resolution,w.role,w.pen_id as "penId",p.name as pen,
                        a.login_norm as login,w.current_status in ('OPEN','UNASSIGNED') and w.due_at<=now() as overdue
                        """
                        + visible(v, messages, args);
        if (id != null) {
            var rows = db.queryForList(sql + " and " + alias + ".id=?", append(args, id));
            require(!rows.isEmpty(), 404, "NOT_FOUND");
            return rows.getFirst();
        }
        int limit = query.limit() == null ? 20 : query.limit();
        require(limit > 0 && limit <= 100, 400, "INVALID_REQUEST");
        if (query.status() != null) {
            switch (query.status()) {
                case "READ", "UNREAD" -> {
                    require(messages, 400, "INVALID_REQUEST");
                    sql +=
                            query.status().equals("READ")
                                    ? " and n.read_at is not null"
                                    : " and n.read_at is null";
                }
                case "PENDING" -> sql += " and w.current_status in ('OPEN','UNASSIGNED')";
                case "OVERDUE" ->
                        sql += " and w.current_status in ('OPEN','UNASSIGNED') and w.due_at<=now()";
                default -> {
                    sql += " and w.current_status=?";
                    args.add(query.status());
                }
            }
        }
        if (query.dueBefore() != null) {
            sql += " and w.due_at<?";
            args.add(query.dueBefore());
        }
        if (query.cursor() != null) {
            String anchor =
                    "select "
                            + alias
                            + ".created_at,"
                            + alias
                            + ".id"
                            + visible(v, messages, args)
                            + " and "
                            + alias
                            + ".id=?";
            sql += " and (" + alias + ".created_at," + alias + ".id)<(" + anchor + ")";
            args.add(query.cursor());
        }
        sql += " order by " + alias + ".created_at desc," + alias + ".id desc limit ?";
        return HistoryService.page(db.queryForList(sql, append(args, limit + 1)), limit);
    }

    private Object[] append(List<Object> args, Object value) {
        args.add(value);
        return args.toArray();
    }

    public void read(UUID farm, String space, UUID id) {
        var v = viewer(farm, space, true);
        List<Object> args = new ArrayList<>();
        String sql =
                "update notification set read_at=coalesce(read_at,now()) where id in (select n.id"
                        + visible(v, true, args)
                        + " and n.id=?)";
        require(db.update(sql, append(args, id)) == 1, 404, "NOT_FOUND");
    }

    public Object candidates(UUID farm) {
        access.farm(farm, false).manage();
        return db.queryForList(
                """
                select c.member_id as "memberId",c.login_norm as login,c.role,c.pen_id as "penId",p.name as pen,p.code
                from duty_candidate c join pen p on p.id=c.pen_id where c.farm_id=? order by p.code,c.role,c.login_norm
                """,
                farm);
    }

    private UUID eligible(UUID farm, UUID member, String role, UUID pen) {
        var result =
                db.queryForList(
                        """
                        select account_id from duty_candidate where farm_id=? and member_id=? and role=? and pen_id=?
                        """,
                        UUID.class,
                        farm,
                        member,
                        role,
                        pen);
        require(!result.isEmpty(), 422, "INELIGIBLE_MEMBER");
        return result.getFirst();
    }

    public UUID create(UUID farm, Duty body) {
        var scope = access.farm(farm, true);
        scope.manage();
        return access.command(
                scope.user(),
                farm,
                body,
                null,
                () -> {
                    require(
                            body.dueAt() != null && body.dueAt().isAfter(OffsetDateTime.now()),
                            422,
                            "INVALID_DEADLINE");
                    require(
                            "NORMAL".equals(body.priority()) || "URGENT".equals(body.priority()),
                            422,
                            "DOMAIN_VALIDATION");
                    UUID who = eligible(farm, body.memberId(), body.role(), body.penId());
                    return db.queryForObject(
                            """
                            insert into work_item(space,farm_id,kind,title,assignee,role,pen_id,priority,due_at)
                            values('FARM',?,'DUTY',?,?,?,?,?,?) returning id
                            """,
                            UUID.class,
                            farm,
                            field(body.title(), 100),
                            who,
                            body.role(),
                            body.penId(),
                            body.priority(),
                            body.dueAt());
                });
    }

    public UUID change(UUID farm, UUID id, String action, Duty body) {
        Viewer v = viewer(farm, null, true);
        if (!action.equals("complete")) require(v.manager(), 403, "ACTION_FORBIDDEN");
        var args = new ArrayList<Object>();
        var rows =
                db.queryForList(
                        "select w.*"
                                + visible(v, false, args)
                                + " and w.kind='DUTY' and w.id=? for update of w",
                        append(args, id));
        require(!rows.isEmpty(), 404, "NOT_FOUND");
        var row = rows.getFirst();
        if (action.equals("complete"))
            require(v.user().id().equals(row.get("assignee")), 403, "ACTION_FORBIDDEN");
        return access.command(
                v.user(),
                farm,
                body,
                field(body.reason(), 240),
                () -> {
                    require(
                            (long) row.get("row_version") == access.version(),
                            412,
                            "VERSION_MISMATCH");
                    require("OPEN".equals(row.get("status")), 409, "WORK_CLOSED");
                    if (action.equals("reassign")) {
                        UUID who =
                                eligible(
                                        farm,
                                        body.memberId(),
                                        (String) row.get("role"),
                                        (UUID) row.get("pen_id"));
                        require(!who.equals(row.get("assignee")), 409, "SAME_MEMBER");
                        db.update(
                                """
                                update work_item set assignee=?,queue=null,round_no=round_no+1,row_version=row_version+1 where id=?
                                """,
                                who,
                                id);
                    } else {
                        db.update(
                                """
                                update work_item set status=?,closed_at=now(),resolution=?,row_version=row_version+1 where id=?
                                """,
                                action.equals("complete") ? "DONE" : "CANCELLED",
                                body.reason(),
                                id);
                    }
                    return id;
                });
    }
}
