package com.apirat.shop.order.domain.model;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

/**
 * How long an order may stay in a state before the platform moves it on by itself.
 */
public record OrderDeadlines(
        Duration shipWithin, Duration completeAfter, Duration answerReturnWithin, Duration exchangeWithin) {

    /** A day begins for everybody when it begins in Thailand. */
    private static final ZoneId ZONE = ZoneId.of("Asia/Bangkok");

    /** When the platform acts on this order, or null when it never will. */
    public Instant of(Order order) {
        return switch (order.status()) {
            case PAID -> canShipFrom(order).plus(shipWithin);
            case SHIPPED -> order.statusChangedAt().plus(completeAfter);
            case RETURN_REQUESTED, EXCHANGE_REQUESTED -> order.statusChangedAt().plus(answerReturnWithin);
            case EXCHANGE_ACCEPTED -> order.statusChangedAt().plus(exchangeWithin);
            case PENDING_STOCK, PENDING_PAYMENT, RETURN_DISPUTED, RETURNED, COMPLETED, CANCELLED -> null;
        };
    }

    /** The time to send an order begins when it is paid, and not before the shop has everything in it. */
    private static Instant canShipFrom(Order order) {
        LocalDate shipsOn = order.delivery() == null ? null : order.delivery().shipsOn();
        Instant begins =
                shipsOn == null ? Instant.MIN : shipsOn.atStartOfDay(ZONE).toInstant();
        return begins.isAfter(order.statusChangedAt()) ? begins : order.statusChangedAt();
    }
}
