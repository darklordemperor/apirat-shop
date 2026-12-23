package com.apirat.shop.order.infrastructure.scheduling;

import com.apirat.shop.order.application.usecase.OrderLifecycleUseCase;
import com.apirat.shop.order.application.usecase.ReturnOrderUseCase;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class OrderTimeoutJob {

    private static final Logger log = LoggerFactory.getLogger(OrderTimeoutJob.class);

    private final OrderLifecycleUseCase orders;
    private final ReturnOrderUseCase returns;

    public OrderTimeoutJob(OrderLifecycleUseCase orders, ReturnOrderUseCase returns) {
        this.orders = orders;
        this.returns = returns;
    }

    @Scheduled(fixedDelayString = "${app.order.timeout-poll-interval-ms:60000}")
    public void closeOverdueOrders() {
        int cancelled = orders.cancelUnshipped();
        int completed = orders.completeUnconfirmed();
        int returned = returns.acceptUnanswered();
        if (cancelled + completed + returned > 0) {
            log.info("Closed overdue orders: {} cancelled, {} completed, {} returned", cancelled, completed, returned);
        }
    }
}
