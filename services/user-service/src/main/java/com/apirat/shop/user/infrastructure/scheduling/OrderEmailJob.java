package com.apirat.shop.user.infrastructure.scheduling;

import com.apirat.shop.user.application.usecase.OrderEmailUseCase;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class OrderEmailJob {

    private final OrderEmailUseCase emails;

    public OrderEmailJob(OrderEmailUseCase emails) {
        this.emails = emails;
    }

    @Scheduled(fixedDelayString = "${app.mail.poll-interval:5s}")
    public void send() {
        while (emails.sendNext()) {
            // One after the other
        }
    }
}
