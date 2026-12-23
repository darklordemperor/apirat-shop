package com.apirat.shop.order.domain.model;

import java.time.Duration;
import java.time.Instant;

/**
 * How long an order may stay in a state before the platform moves it on by itself.
 */
public record OrderDeadlines(Duration shipWithin, Duration completeAfter, Duration answerReturnWithin) {

    /** When the platform acts on this order, or null when it never will. */
    public Instant of(Order order) {
        return switch (order.status()) {
            case PAID -> order.statusChangedAt().plus(shipWithin);
            case SHIPPED -> order.statusChangedAt().plus(completeAfter);
            case RETURN_REQUESTED -> order.statusChangedAt().plus(answerReturnWithin);
            case PENDING_STOCK, PENDING_PAYMENT, RETURN_DISPUTED, RETURNED, COMPLETED, CANCELLED -> null;
        };
    }
}
