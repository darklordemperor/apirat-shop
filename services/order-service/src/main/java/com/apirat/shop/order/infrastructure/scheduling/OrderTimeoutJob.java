package com.apirat.shop.order.infrastructure.scheduling;

import com.apirat.shop.order.application.usecase.OrderLifecycleUseCase;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class OrderTimeoutJob {

    private static final Logger log = LoggerFactory.getLogger(OrderTimeoutJob.class);

    private final OrderLifecycleUseCase orders;

    public OrderTimeoutJob(OrderLifecycleUseCase orders) {
        this.orders = orders;
    }

    @Scheduled(fixedDelayString = "${app.order.timeout-poll-interval-ms:60000}")
    public void closeOverdueOrders() {
        int cancelled = orders.cancelUnshipped();
        int completed = orders.completeUnconfirmed();
        if (cancelled + completed > 0) {
            log.info("Closed overdue orders: {} cancelled, {} completed", cancelled, completed);
        }
    }
}
