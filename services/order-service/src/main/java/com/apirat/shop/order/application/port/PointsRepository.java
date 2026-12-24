package com.apirat.shop.order.application.port;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Points come in lots, one for each order that brought some. A lot expires as a whole. */
public interface PointsRepository {

    int balance(String customerKeycloakSub, Instant now);

    /** The lot that expires first and still has points; null without one. */
    Expiring nextToExpire(String customerKeycloakSub, Instant now);

    /** Newest first. */
    List<Entry> findHistory(String customerKeycloakSub, Instant now, int limit);

    /**
     * Uses points for a checkout, first those that expire first. Returns false when there are not enough any more; the
     * caller must then roll back.
     */
    boolean take(UUID checkoutId, String customerKeycloakSub, int points, Instant now);

    void addEarned(UUID orderId, int points, Instant now, Instant expiresAt);

    /** Points that an order used. They live as long as before, but at least until {@code minExpiresAt}. */
    void giveBack(UUID orderId, int points, Instant now, Instant minExpiresAt);

    enum Kind {
        EARNED,
        RETURNED,
        USED,
        EXPIRED
    }

    record Expiring(int points, Instant at) {
    }

    /** {@code points} is negative for those that are gone. {@code orderId} is null when a whole checkout used them. */
    record Entry(Kind kind, int points, UUID orderId, Instant at, Instant expiresAt) {
    }
}
