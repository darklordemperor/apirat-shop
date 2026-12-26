package com.apirat.shop.catalog.infrastructure.scheduling;

import com.apirat.shop.catalog.application.usecase.RemindOfReviewsUseCase;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Asks customers for a review of what they have for some days. */
@Component
public class ReviewReminderJob {

    private static final Logger log = LoggerFactory.getLogger(ReviewReminderJob.class);

    private final RemindOfReviewsUseCase reminders;

    public ReviewReminderJob(RemindOfReviewsUseCase reminders) {
        this.reminders = reminders;
    }

    @Scheduled(fixedDelayString = "${app.review-reminder.poll-interval-ms:60000}")
    public void remindDue() {
        int asked = reminders.remindDue();
        if (asked > 0) {
            log.info("{} customers were asked for a review", asked);
        }
    }
}
