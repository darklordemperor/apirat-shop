package com.apirat.shop.contracts.events;

import java.time.Instant;
import java.util.List;

/** These customers collected a coupon, did not use it, and have about a day left. It comes once per customer and coupon. */
public record CouponExpiringEvent(
        List<String> recipientKeycloakSubs, String code, Instant expiresAt, Instant happenedAt) {

    public static final String TOPIC = "order.coupon-expiring.v1";
}
