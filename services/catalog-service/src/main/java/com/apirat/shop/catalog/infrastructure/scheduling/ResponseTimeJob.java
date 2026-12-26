package com.apirat.shop.catalog.infrastructure.scheduling;

import com.apirat.shop.catalog.application.usecase.AutoReplyUseCase;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Counts how fast shops answer in their chats. */
@Component
public class ResponseTimeJob {

    private final AutoReplyUseCase replies;

    public ResponseTimeJob(AutoReplyUseCase replies) {
        this.replies = replies;
    }

    @Scheduled(fixedDelayString = "${app.response-time.interval-ms:3600000}")
    public void count() {
        replies.countResponseTimes();
    }
}
