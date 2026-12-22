package com.apirat.shop.user.domain.model;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * {@code upgradedTermId} is set only for upgrades. {@code fullPrice} is the list price of a whole term, which
 * differs from the prorated {@code amount} of an upgrade.
 */
public record SubscriptionPurchase(
        UUID id,
        UUID userId,
        PurchaseKind kind,
        MembershipTier tier,
        BillingPeriod period,
        BigDecimal amount,
        BigDecimal fullPrice,
        UUID upgradedTermId,
        PurchaseStatus status,
        Instant expiresAt,
        Instant createdAt
) {

    public boolean isPayableAt(Instant now) {
        return status == PurchaseStatus.PENDING_PAYMENT && now.isBefore(expiresAt);
    }
}
