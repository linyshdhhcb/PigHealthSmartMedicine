package com.linyi.pighealth.health;

import static com.linyi.pighealth.system.ApiError.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.linyi.pighealth.system.*;
import com.linyi.pighealth.system.Access.Scope;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.time.OffsetDateTime;
import java.util.*;
import java.util.function.Supplier;

@Component
class FieldStore {
    final JdbcTemplate db;
    final Access access;
    final ObjectMapper json;

    FieldStore(JdbcTemplate db, Access access, ObjectMapper json) {
        this.db = db;
        this.access = access;
        this.json = json;
    }

    Map<String, Object> one(String sql, Object... params) {
        var rows = db.queryForList(sql, params);
        require(!rows.isEmpty(), 404, "NOT_FOUND");
        return rows.getFirst();
    }

    UUID candidate(UUID farm, UUID member, UUID pen, String role) {
        return (UUID)
                one(
                                "select account_id from duty_candidate where farm_id=? and"
                                        + " member_id=? and pen_id=? and role=?",
                                farm,
                                member,
                                pen,
                                role)
                        .get("account_id");
    }

    void area(Scope s, UUID pen, String role) {
        if (role == null && s.manager()) return;
        require(
                !db.queryForList(
                                """
                                select 1 from duty_candidate where farm_id=? and account_id=? and pen_id=?
                                and (role=? or ?::text is null)
                                """,
                                s.farmId(),
                                s.user().id(),
                                pen,
                                role,
                                role)
                        .isEmpty(),
                404,
                "NOT_FOUND");
    }

    Map<String, Object> position(UUID farm, UUID batch, UUID pen, OffsetDateTime observed) {
        var row =
                one(
                        "select * from health_position where farm_id=? and batch_id=? and pen_id=?",
                        farm,
                        batch,
                        pen);
        if (observed != null) {
            require(!observed.isAfter(OffsetDateTime.now()), 422, "INVALID_TIME");
            var counts =
                    db.queryForList(
                            """
                            select l.resulting_count from stock_entry l join stock_event e on e.id=l.event_id
                            where l.farm_id=? and l.batch_id=? and l.pen_id=? and e.happened_at<=?
                            order by e.happened_at desc limit 1
                            """,
                            Integer.class,
                            farm,
                            batch,
                            pen,
                            observed);
            require(!counts.isEmpty() && counts.getFirst() > 0, 422, "NO_STOCK_AT_TIME");
            row.put("head_count", counts.getFirst());
        }
        return row;
    }

    String encode(Object data) {
        return json.valueToTree(data).toString();
    }

    UUID submit(Scope s, String kind, UUID clientId, Object body, Supplier<UUID> create) {
        String payload = kind + "|" + encode(body);
        return access.command(
                s.user(),
                s.farmId(),
                payload,
                null,
                () -> {
                    if (clientId == null) return create.get();
                    var prior =
                            db.queryForList(
                                    """
                                    select subject,digest=encode(sha256(convert_to(?,'UTF8')),'hex') as matches
                                    from health_submission where farm_id=? and actor=? and client_event_id=?
                                    """,
                                    payload,
                                    s.farmId(),
                                    s.user().id(),
                                    clientId);
                    if (!prior.isEmpty()) {
                        require((boolean) prior.getFirst().get("matches"), 409, "KEY_REUSED");
                        return (UUID) prior.getFirst().get("subject");
                    }
                    UUID id = create.get();
                    db.update(
                            "insert into health_submission"
                                    + " values(?,?,?,encode(sha256(convert_to(?,'UTF8')),'hex'),?)",
                            s.farmId(),
                            s.user().id(),
                            clientId,
                            payload,
                            id);
                    return id;
                });
    }
}
