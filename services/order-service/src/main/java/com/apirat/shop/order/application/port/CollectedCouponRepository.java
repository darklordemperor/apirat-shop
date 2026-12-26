package com.apirat.shop.order.application.port;

import com.apirat.shop.order.domain.model.Coupon;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface CollectedCouponRepository {

    /** Changes nothing when the customer has it, or has {@code limit} of them. Returns whether they have it now. */
    boolean add(String customerKeycloakSub, UUID couponId, int limit, Instant now);

    void remove(String customerKeycloakSub, UUID couponId);

    /** Those that are not expired. What expires first comes first. */
    List<Coupon> find(String customerKeycloakSub, Instant now);

    /**
     * Who has to hear that a coupon expires before {@code until}, because they never used it. Who collected it when it
     * already had so little time left knows. Each entry is given only once.
     */
    List<Expiring> takeExpiring(Instant now, Instant until, int limit);

    /** Forgets the entries of coupons that expired. */
    void deleteExpired(Instant now);

    record Expiring(String customerKeycloakSub, String code, Instant expiresAt) {}
}
