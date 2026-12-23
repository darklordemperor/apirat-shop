package com.apirat.shop.user.application.port;

import com.apirat.shop.user.domain.model.Notification;
import java.time.Instant;
import java.util.List;

public interface NotificationRepository {

    void insert(Notification notification);

    /** Newest first. */
    NotificationPage find(String recipientKeycloakSub, int page, int size);

    long countUnread(String recipientKeycloakSub);

    /** Only those created until then, so one that arrives meanwhile stays unread. */
    void markRead(String recipientKeycloakSub, Instant createdUntil, Instant now);

    int deleteCreatedBefore(Instant before);

    record NotificationPage(List<Notification> items, int page, int size, long totalItems) {
    }
}
