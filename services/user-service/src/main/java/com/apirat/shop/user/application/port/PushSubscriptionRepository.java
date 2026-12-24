package com.apirat.shop.user.application.port;

import com.apirat.shop.user.domain.model.Notification;
import com.apirat.shop.user.domain.model.PushSubscription;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Also what still has to be sent; {@link NotificationRepository#insert} adds to that. */
public interface PushSubscriptionRepository {

    List<String> findEndpoints(String keycloakSub);

    /** A browser has only one: the endpoint moves to whoever uses the browser now. Only the newest of a user stay. */
    void save(PushSubscription subscription, int keep, Instant now);

    void delete(UUID id);

    /** Locked until the transaction ends; other instances skip it. */
    Optional<WaitingPush> lockNextDue(Instant now);

    void remove(WaitingPush push);

    void retryAt(WaitingPush push, Instant nextAttempt);

    record WaitingPush(Notification notification, PushSubscription subscription, int attempts) {
    }
}
