package com.apirat.shop.order.application.port;

import com.apirat.shop.order.domain.model.Coupon;
import com.apirat.shop.order.domain.model.CouponSelection;
import com.apirat.shop.order.domain.model.Membership;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

public interface CouponRepository {

    /** Returns false, storing nothing, when the code is already taken. */
    boolean insert(Coupon coupon);

    Optional<Coupon> findById(UUID id);

    /** Unknown codes are left out. */
    List<Coupon> findByCodes(Collection<String> codes);

    /** Active, started, unexpired and not used up: every platform coupon and those of the given shops. */
    List<Coupon> findUsable(Collection<UUID> shopIds, Instant now);

    /** Coupons with a limit per customer that this customer reached. */
    Set<UUID> findUsedUpBy(String customerKeycloakSub);

    /** Newest first. */
    List<Coupon> findPlatformCoupons();

    /** Newest first. */
    List<Coupon> findBySeller(String sellerKeycloakSub);

    void setActive(UUID id, boolean active, Instant now);

    /** Member coupons the customer used in the month that starts at {@code periodStart}. */
    int countMemberCoupons(String customerKeycloakSub, Instant periodStart);

    /**
     * Counts {@code uses} more member coupons in this month. Returns false, counting nothing, when that would
     * exceed the quota. Must come before {@link #redeem}, so that all transactions lock in the same order.
     */
    boolean takeMemberQuota(String customerKeycloakSub, Membership membership, int uses);

    /**
     * Takes one use for the checkout. Returns false when the coupon was used up, by everyone or by this customer,
     * stopped or expired in the meantime; the caller must then roll back. {@code quotaPeriodStart} is null unless the coupon was counted
     * by {@link #takeMemberQuota}.
     */
    boolean redeem(UUID checkoutId, CouponSelection.Applied applied, Instant quotaPeriodStart, Instant now);

    /**
     * Gives the uses of a checkout, and their member quota, back once all of its orders are cancelled, except
     * for expired coupons.
     * Does nothing while an order is still alive or when they were already returned.
     */
    void returnUses(UUID checkoutId, Instant now);
}
