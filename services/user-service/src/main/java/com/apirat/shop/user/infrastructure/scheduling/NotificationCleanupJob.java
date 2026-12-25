package com.apirat.shop.user.infrastructure.scheduling;

import com.apirat.shop.user.application.usecase.NotificationUseCase;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class NotificationCleanupJob {

    private static final Logger log = LoggerFactory.getLogger(NotificationCleanupJob.class);

    private final NotificationUseCase notifications;

    public NotificationCleanupJob(NotificationUseCase notifications) {
        this.notifications = notifications;
    }

    @Scheduled(
            initialDelayString = "${app.event-history.initial-delay:1m}",
            fixedDelayString = "${app.event-history.cleanup-interval:1h}")
    public void deleteOld() {
        int deleted = notifications.deleteOld();
        if (deleted > 0) {
            log.info("Deleted {} old notifications", deleted);
        }
    }
}
