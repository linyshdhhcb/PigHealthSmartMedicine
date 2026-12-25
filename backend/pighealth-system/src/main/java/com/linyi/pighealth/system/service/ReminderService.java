package com.linyi.pighealth.system.service;

import com.linyi.pighealth.system.integration.ReminderGateway;
import com.linyi.pighealth.system.integration.ReminderEmailGateway;
import com.linyi.pighealth.system.security.Access;
import com.linyi.pighealth.system.vo.ReminderViews.*;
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
    private final ReminderEmailGateway email;
    private final InboxService inbox;

    public ReminderService(Access access, ReminderMapper mapper, ReminderGateway gateway, ReminderEmailGateway email, InboxService inbox) {
        this.access = access; this.mapper = mapper; this.gateway = gateway; this.email = email; this.inbox = inbox;
    }

    private boolean configured(String channel) {
        return "EMAIL".equals(channel) ? email.configured() : gateway.configured();
    }

    public Object status() {
        var user = access.current();
        var subscriptions = mapper.findSubscriptions(user.id());
        var result = new LinkedHashMap<String, Object>();
        var channels = new ArrayList<Channel>();
        boolean verified = mapper.verifiedEmail(user.id()) != null;
        for (String type : List.of("GATEWAY", "EMAIL")) {
            boolean ready = configured(type);
            boolean eligible = !"EMAIL".equals(type) || verified;
            var sub = subscriptions.stream().filter(s -> s.channel().equals(type)).findFirst().orElse(null);
            List<Delivery> items = sub == null ? List.of() : mapper.findDeliveries(sub.id()).stream()
                    .filter(row -> inbox.canRemind(user.id(), row.notificationId()))
                    .map(row -> new Delivery(row.id(), row.state(), row.attempt(), row.retries(), row.lastError(),
                            row.createdAt(), row.nextAt(), row.sentAt(), row.failedAt(),
                            ready && eligible && "FAILED".equals(row.state()) && row.retries() < 3
                            && !"UNKNOWN".equals(row.lastError())))
                    .toList();
            channels.add(new Channel(type,ready,eligible,sub == null ? null : sub.id(),items));
            // Legacy clients retain the original gateway-only shape.
            if ("GATEWAY".equals(type)) {
                result.put("configured", ready);
                if (sub != null) { result.put("subscriptionId",sub.id()); result.put("items",items); }
            }
        }
        result.put("channels",channels);
        return result;
    }

    public UUID subscribe(String channel) {
        var user = access.current();
        require(Set.of("EMAIL","GATEWAY").contains(channel),422,"INVALID_REQUEST");
        require(configured(channel),409,"REMINDER_UNAVAILABLE");
        return access.command(user,null,"GATEWAY".equals(channel) ? "subscribe" : "subscribe:EMAIL","订阅外部待办提醒",() -> {
            require(!"EMAIL".equals(channel) || mapper.lockVerifiedEmail(user.id()) != null,
                    409,"EMAIL_NOT_VERIFIED");
            var ids = mapper.subscribe(user.id(),channel);
            require(!ids.isEmpty(),409,"SUBSCRIPTION_CHANGED");
            return ids.getFirst();
        });
    }

    public UUID stop(UUID id) {
        var user = access.current();
        return access.command(user,null,id,"退订外部待办提醒",() -> {
            require(mapper.stopSubscription(id,user.id()) == 1,404,"NOT_FOUND"); return id;
        });
    }

    public UUID retry(UUID id) { return retry(id,access.current(),false); }
    public UUID platformRetry(UUID id) { return retry(id,access.platform(),true); }
    private UUID retry(UUID id, Access.User user, boolean operator) {
        return access.command(user,null,id,"重试外部待办提醒",() -> {
            var rows = mapper.lockRetryableDelivery(id,operator,user.id());
            require(!rows.isEmpty() && inbox.canRemind(rows.getFirst().accountId(), rows.getFirst().notificationId()),404,"NOT_FOUND");
            var row = rows.getFirst();
            require(configured(row.channel()),409,"REMINDER_UNAVAILABLE");
            require(!"EMAIL".equals(row.channel()) || mapper.verifiedEmail(row.accountId()) != null,404,"NOT_FOUND");
            mapper.retryDelivery(id);
            return id;
        });
    }
}
