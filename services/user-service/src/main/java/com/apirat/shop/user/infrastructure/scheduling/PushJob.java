package com.apirat.shop.user.infrastructure.scheduling;

import com.apirat.shop.user.application.usecase.PushUseCase;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class PushJob {

    private final PushUseCase pushes;

    public PushJob(PushUseCase pushes) {
        this.pushes = pushes;
    }

    @Scheduled(fixedDelayString = "${app.push.poll-interval:2s}")
    public void send() {
        while (pushes.sendNext()) {
            // One after the other
        }
    }
}
