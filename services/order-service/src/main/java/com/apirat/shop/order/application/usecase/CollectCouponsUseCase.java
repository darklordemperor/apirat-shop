package com.apirat.shop.order.application.usecase;

import com.apirat.shop.contracts.events.CouponExpiringEvent;
import com.apirat.shop.order.application.port.CollectedCouponRepository;
import com.apirat.shop.order.application.port.CollectedCouponRepository.Expiring;
import com.apirat.shop.order.application.port.CouponRepository;
import com.apirat.shop.order.domain.exception.BusinessConflictException;
import com.apirat.shop.order.domain.exception.ResourceNotFoundException;
import com.apirat.shop.order.domain.model.Coupon;
import com.apirat.shop.order.domain.model.CouponRejection;
import com.apirat.shop.support.port.EventOutbox;
import com.apirat.shop.support.port.TransactionRunner;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Coupons that customers put aside to find them again. A coupon does not have to be collected before it can be used, and
 * collecting one reserves nothing.
 */
public class CollectCouponsUseCase {

    private static final int MAX_COLLECTED = 100;
    private static final int MAX_OFFERS = 20;
    private static final Duration NOTICE = Duration.ofDays(1);
    private static final int BATCH_SIZE = 500;

    private final CouponRepository coupons;
    private final CollectedCouponRepository collected;
    private final EventOutbox outbox;
    private final TransactionRunner transactions;
    private final Clock clock;

    public CollectCouponsUseCase(
            CouponRepository coupons,
            CollectedCouponRepository collected,
            EventOutbox outbox,
            TransactionRunner transactions,
            Clock clock) {
        this.coupons = coupons;
        this.collected = collected;
        this.outbox = outbox;
        this.transactions = transactions;
        this.clock = clock;
    }

    /** {@code rejection} is null when nothing about the coupon itself or its earlier use speaks against it. */
    public record CollectedCoupon(Coupon coupon, CouponRejection rejection) {}

    /** What everybody can collect now: from this shop, or from the platform without a shop. */
    public List<Coupon> listOffers(UUID shopId) {
        List<UUID> shops = shopId == null ? List.of() : List.of(shopId);
        return coupons.findUsable(shops, Instant.now(clock)).stream()
                .filter(coupon -> shopId == null || shopId.equals(coupon.shopId()))
                .limit(MAX_OFFERS)
                .toList();
    }

    public List<CollectedCoupon> list(String customerKeycloakSub) {
        Instant now = Instant.now(clock);
        Set<UUID> usedUp = coupons.findUsedUpBy(customerKeycloakSub);
        return collected.find(customerKeycloakSub, now).stream()
                .map(coupon -> new CollectedCoupon(
                        coupon,
                        usedUp.contains(coupon.id())
                                ? CouponRejection.CUSTOMER_LIMIT
                                : coupon.unavailability(now).orElse(null)))
                .toList();
    }

    public void collect(String customerKeycloakSub, UUID couponId) {
        Instant now = Instant.now(clock);
        coupons.findById(couponId)
                .filter(coupon -> coupon.unavailability(now).isEmpty())
                .orElseThrow(() -> new ResourceNotFoundException("Coupon not found"));
        if (!collected.add(customerKeycloakSub, couponId, MAX_COLLECTED, now)) {
            throw new BusinessConflictException(
                    "coupons-full", "At most %d coupons can be collected".formatted(MAX_COLLECTED));
        }
    }

    public void discard(String customerKeycloakSub, UUID couponId) {
        collected.remove(customerKeycloakSub, couponId);
    }

    /** Tells customers a day before a coupon they did not use expires. Returns how many heard of one. */
    public int remindOfExpiring() {
        return transactions.inTransaction(() -> {
            Instant now = Instant.now(clock);
            collected.deleteExpired(now);
            List<Expiring> expiring = collected.takeExpiring(now, now.plus(NOTICE), BATCH_SIZE);
            Map<String, List<Expiring>> byCode =
                    expiring.stream().collect(Collectors.groupingBy(Expiring::code, TreeMap::new, Collectors.toList()));
            byCode.forEach((code, entries) -> outbox.append(
                    CouponExpiringEvent.TOPIC,
                    "coupon",
                    code,
                    now,
                    new CouponExpiringEvent(
                            entries.stream().map(Expiring::customerKeycloakSub).toList(),
                            code,
                            entries.getFirst().expiresAt(),
                            now)));
            return expiring.size();
        });
    }
}
