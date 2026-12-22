package com.apirat.shop.payment.infrastructure.scheduling;

import com.apirat.shop.payment.application.usecase.RefundOrderUseCase;
import com.apirat.shop.payment.domain.model.SimulatedOutcome;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class RefundRetryJob {

    private static final Logger log = LoggerFactory.getLogger(RefundRetryJob.class);

    private final RefundOrderUseCase refundOrder;
    private final SimulatedOutcome outcome;

    public RefundRetryJob(
            RefundOrderUseCase refundOrder,
            @Value("${app.refund.retry-outcome:SUCCESS}") SimulatedOutcome outcome
    ) {
        this.refundOrder = refundOrder;
        this.outcome = outcome;
    }

    @Scheduled(fixedDelayString = "${app.refund.retry-poll-interval-ms:15000}")
    public void retryDueRefunds() {
        int retried = refundOrder.retryDue(outcome);
        if (retried > 0) {
            log.info("Retried {} refunds: {}", retried, outcome);
        }
    }
}
