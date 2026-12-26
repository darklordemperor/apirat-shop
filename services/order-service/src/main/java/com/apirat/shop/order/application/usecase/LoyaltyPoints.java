package com.apirat.shop.order.application.usecase;

import com.apirat.shop.order.application.port.PointsRepository;
import com.apirat.shop.order.application.port.PointsRepository.Entry;
import com.apirat.shop.order.application.port.PointsRepository.Expiring;
import com.apirat.shop.order.domain.exception.BusinessConflictException;
import com.apirat.shop.order.domain.model.Checkout;
import com.apirat.shop.order.domain.model.Order;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

/**
 * Customers earn points when they receive an order and use them as a discount on another one. What changes the points
 * must be called in the transaction that changes the order.
 */
public class LoyaltyPoints {

    private static final Duration VALID_FOR = Duration.ofDays(365);
    /** Points that come back can be used for at least this long. */
    private static final Duration MIN_VALID_AFTER_RETURN = Duration.ofDays(30);

    private static final int HISTORY_SIZE = 50;

    private final PointsRepository points;
    private final Clock clock;

    public LoyaltyPoints(PointsRepository points, Clock clock) {
        this.points = points;
        this.clock = clock;
    }

    /** {@code expiring} are the points that expire first; null without any. */
    public record Account(int balance, Expiring expiring, List<Entry> entries) {}

    public Account getAccount(String customerKeycloakSub) {
        Instant now = Instant.now(clock);
        return new Account(
                points.balance(customerKeycloakSub, now),
                points.nextToExpire(customerKeycloakSub, now),
                points.findHistory(customerKeycloakSub, now, HISTORY_SIZE));
    }

    int balance(String customerKeycloakSub, Instant now) {
        return points.balance(customerKeycloakSub, now);
    }

    void take(Checkout checkout) {
        int used = checkout.pointsDiscount().intValueExact();
        if (used > 0 && !points.take(checkout.id(), checkout.customerKeycloakSub(), used, checkout.createdAt())) {
            throw new BusinessConflictException(
                    "points-changed", "There are fewer points left; please review the cart");
        }
    }

    /** All points that a cancelled order used. */
    void giveBack(Order order, Instant now) {
        giveBack(order, order.pointsDiscount().intValueExact(), now);
    }

    void giveBack(Order order, int returned, Instant now) {
        if (returned > 0) {
            points.giveBack(order.id(), returned, now, now.plus(MIN_VALID_AFTER_RETURN));
        }
    }

    /** Only for what the customer keeps. Nothing can be returned after this, so points are never taken away again. */
    void earn(Order order, Instant now) {
        int earned = order.pointsEarned();
        if (earned > 0) {
            points.addEarned(order.id(), earned, now, now.plus(VALID_FOR));
        }
    }
}
