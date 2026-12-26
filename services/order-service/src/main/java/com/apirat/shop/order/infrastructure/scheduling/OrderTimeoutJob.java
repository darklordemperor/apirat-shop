package com.apirat.shop.order.infrastructure.scheduling;

import com.apirat.shop.order.application.usecase.ExchangeOrderUseCase;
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
    private final ExchangeOrderUseCase exchanges;

    public OrderTimeoutJob(OrderLifecycleUseCase orders, ReturnOrderUseCase returns, ExchangeOrderUseCase exchanges) {
        this.orders = orders;
        this.returns = returns;
        this.exchanges = exchanges;
    }

    @Scheduled(fixedDelayString = "${app.order.timeout-poll-interval-ms:60000}")
    public void closeOverdueOrders() {
        int cancelled = orders.cancelUnshipped();
        int completed = orders.completeUnconfirmed();
        int returned = returns.acceptUnanswered();
        int exchangesEnded = exchanges.endOverdue();
        if (cancelled + completed + returned + exchangesEnded > 0) {
            log.info(
                    "Closed overdue orders: {} cancelled, {} completed, {} returned, {} exchanges ended",
                    cancelled,
                    completed,
                    returned,
                    exchangesEnded);
        }
    }
}
