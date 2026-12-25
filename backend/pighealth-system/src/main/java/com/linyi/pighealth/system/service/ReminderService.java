package com.linyi.pighealth.system.service;

import com.linyi.pighealth.system.integration.ReminderGateway;
import com.linyi.pighealth.system.security.Access;

import static com.linyi.pighealth.system.exception.ApiError.*;

import com.linyi.pighealth.system.mapper.ReminderMapper;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

@org.springframework.stereotype.Service
@Transactional
public class ReminderService {
    private final Access access;
    private final ReminderMapper mapper;
    private final ReminderGateway gateway;
    private final InboxService inbox;

    public ReminderService(
            Access access, ReminderMapper mapper, ReminderGateway gateway, InboxService inbox) {
        this.access = access;
        this.mapper = mapper;
        this.gateway = gateway;
        this.inbox = inbox;
    }

    public Object status() {
        var user = access.current();
        var result = new LinkedHashMap<String, Object>();
        result.put("configured", gateway.configured());
        var subscriptions =
                mapper.findSubscriptions(user.id());
        if (subscriptions.isEmpty()) return result;
        var subscription = subscriptions.getFirst();
        result.put("subscriptionId", subscription);
        var items =
                mapper.findDeliveries(subscription);
        items.removeIf(row -> !inbox.canRemind(user.id(), (UUID) row.remove("notification_id")));
        result.put("items", items);
        return result;
    }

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
                            mapper.subscribe(user.id());
                    require(!ids.isEmpty(), 409, "SUBSCRIPTION_CHANGED");
                    return ids.getFirst();
                });
    }

    public UUID stop(UUID id) {
        var user = access.current();
        return access.command(
                user,
                null,
                id,
                "退订外部待办提醒",
                () -> {
                    require(
                            mapper.stopSubscription(id, user.id())
                                    == 1,
                            404,
                            "NOT_FOUND");
                    return id;
                });
    }

    public UUID retry(UUID id) {
        return retry(id, access.current(), false);
    }

    public UUID platformRetry(UUID id) {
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
                            mapper.lockRetryableDelivery(id, operator, user.id());
                    require(
                            !rows.isEmpty()
                                    && inbox.canRemind(
                                            (UUID) rows.getFirst().get("account_id"),
                                            (UUID) rows.getFirst().get("notification_id")),
                            404,
                            "NOT_FOUND");
                    mapper.retryDelivery(id);
                    return id;
                });
    }
}
