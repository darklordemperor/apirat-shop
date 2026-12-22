package com.apirat.shop.order.application.port;

import com.apirat.shop.order.domain.model.Coupon;
import com.apirat.shop.order.domain.model.CouponSelection;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface CouponRepository {

    /** Returns false, storing nothing, when the code is already taken. */
    boolean insert(Coupon coupon);

    Optional<Coupon> findById(UUID id);

    /** Unknown codes are left out. */
    List<Coupon> findByCodes(Collection<String> codes);

    /** Active, unexpired and not used up: every platform coupon and those of the given shops. */
    List<Coupon> findUsable(Collection<UUID> shopIds, Instant now);

    /** Newest first. */
    List<Coupon> findPlatformCoupons();

    /** Newest first. */
    List<Coupon> findBySeller(String sellerKeycloakSub);

    void setActive(UUID id, boolean active, Instant now);

    /**
     * Takes one use for the checkout. Returns false when the coupon was used up, stopped or expired in the
     * meantime; the caller must then roll back.
     */
    boolean redeem(UUID checkoutId, CouponSelection.Applied applied, Instant now);

    /**
     * Gives the uses of a checkout back once all of its orders are cancelled, except for expired coupons.
     * Does nothing while an order is still alive or when they were already returned.
     */
    void returnUses(UUID checkoutId, Instant now);
}
