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
            var intervals =
                    db.queryForList(
                            """
                            select event_id,resulting_count from batch_location
                            where farm_id=? and batch_id=? and pen_id=? and from_at<=? and (to_at is null or to_at>?)
                            """,
                            farm,
                            batch,
                            pen,
                            observed,
                            observed);
            require(intervals.size() == 1, 422, "NO_STOCK_AT_TIME");
            // location_version guards the current task. The event identifies the observed balance.
            var interval = intervals.getFirst();
            row.put("head_count", interval.get("resulting_count"));
            row.put("stock_event_id", interval.get("event_id"));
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
