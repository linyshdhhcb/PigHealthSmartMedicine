package com.linyi.pighealth.system;

import static com.linyi.pighealth.system.ApiError.*;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.util.*;

@RestController
@RequestMapping("/api/v1")
@Transactional
public class ReminderController {
    private final Access access;
    private final JdbcTemplate db;
    private final ReminderGateway gateway;
    private final InboxService inbox;

    ReminderController(
            Access access, JdbcTemplate db, ReminderGateway gateway, InboxService inbox) {
        this.access = access;
        this.db = db;
        this.gateway = gateway;
        this.inbox = inbox;
    }

    @GetMapping("/me/reminders")
    public Object status() {
        var user = access.current();
        var result = new LinkedHashMap<String, Object>();
        result.put("configured", gateway.configured());
        var subscriptions =
                db.queryForList(
                        "select id from reminder_subscription where account_id=? and revoked_at is"
                                + " null",
                        UUID.class,
                        user.id());
        if (subscriptions.isEmpty()) return result;
        var subscription = subscriptions.getFirst();
        result.put("subscriptionId", subscription);
        var items =
                db.queryForList(
"""
select d.id,d.state,d.attempt,d.retries,d.last_error as "lastError",d.created_at as "createdAt",d.notification_id
from reminder_delivery d where subscription_id=? and state<>'CANCELLED' and created_at>clock_timestamp()-interval '24 hours'
order by (state='FAILED') desc,created_at desc limit 30
""",
                        subscription);
        items.removeIf(row -> !inbox.canRemind(user.id(), (UUID) row.remove("notification_id")));
        result.put("items", items);
        return result;
    }

    @PostMapping("/me/reminders")
    public UUID subscribe() {
        var user = access.current();
        require(gateway.configured(), 409, "REMINDER_UNAVAILABLE");
        return access.command(
                user,
                null,
                "subscribe",
                "订阅外部待办提醒",
                () -> {
                    var ids =
                            db.queryForList(
                                    "insert into reminder_subscription(account_id) values(?) on"
                                            + " conflict do nothing returning id",
                                    UUID.class,
                                    user.id());
                    require(!ids.isEmpty(), 409, "SUBSCRIPTION_CHANGED");
                    return ids.getFirst();
                });
    }

    @PostMapping("/me/reminders/{id}/stop")
    public UUID stop(@PathVariable UUID id) {
        var user = access.current();
        return access.command(
                user,
                null,
                id,
                "退订外部待办提醒",
                () -> {
                    require(
                            db.update(
                                            "update reminder_subscription set"
                                                    + " revoked_at=clock_timestamp() where id=? and"
                                                    + " account_id=? and revoked_at is null",
                                            id,
                                            user.id())
                                    == 1,
                            404,
                            "NOT_FOUND");
                    return id;
                });
    }

    @PostMapping("/me/reminders/deliveries/{id}/retry")
    public UUID retry(@PathVariable UUID id) {
        return retry(id, access.current(), false);
    }

    @PostMapping("/platform/failures/{id}/retry")
    public UUID platformRetry(@PathVariable UUID id) {
        return retry(id, access.platform(), true);
    }

    private UUID retry(UUID id, Access.User user, boolean operator) {
        require(gateway.configured(), 409, "REMINDER_UNAVAILABLE");
        return access.command(
                user,
                null,
                id,
                "重试外部待办提醒",
                () -> {
                    var rows =
                            db.queryForList(
"""
select d.notification_id,s.account_id from reminder_delivery d join reminder_subscription s on s.id=d.subscription_id
where d.id=? and (? or s.account_id=?) and s.revoked_at is null and d.state='FAILED' and d.retries<3
and d.created_at>clock_timestamp()-interval '24 hours' for update of d
""",
                                    id,
                                    operator,
                                    user.id());
                    require(
                            !rows.isEmpty()
                                    && inbox.canRemind(
                                            (UUID) rows.getFirst().get("account_id"),
                                            (UUID) rows.getFirst().get("notification_id")),
                            404,
                            "NOT_FOUND");
                    db.update(
                            "update reminder_delivery set"
                                + " state='WAITING',retries=retries+1,window_start=attempt,failed_at=null,next_at=clock_timestamp(),last_error=null"
                                + " where id=?",
                            id);
                    return id;
                });
    }
}
