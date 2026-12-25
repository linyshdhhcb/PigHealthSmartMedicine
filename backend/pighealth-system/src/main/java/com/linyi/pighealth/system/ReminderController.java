package com.linyi.pighealth.system;

import static com.linyi.pighealth.system.ApiError.*;

import com.linyi.pighealth.system.mapper.ReminderControllerMapper;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.util.*;

@RestController
@RequestMapping("/api/v1")
@Transactional
public class ReminderController {
    private final Access access;
    private final ReminderControllerMapper mapper;
    private final ReminderGateway gateway;
    private final InboxService inbox;

    ReminderController(
            Access access, ReminderControllerMapper mapper, ReminderGateway gateway, InboxService inbox) {
        this.access = access;
        this.mapper = mapper;
        this.gateway = gateway;
        this.inbox = inbox;
    }

    @GetMapping("/me/reminders")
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
                            mapper.subscribe(user.id());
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
                            mapper.stopSubscription(id, user.id())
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
