package com.apirat.shop.payment.application.port;

import com.apirat.shop.payment.domain.model.PaymentStatus;
import com.apirat.shop.payment.domain.model.RefundStatus;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Collection;
import java.util.Map;
import java.util.UUID;

/** What was recorded about many checkouts and orders, to compare it with what should have been. */
public interface PaymentBooks {

    /** By checkout. */
    Map<UUID, Charged> findPayments(Collection<UUID> checkoutIds);

    /** By order. */
    Map<UUID, PaidBack> findRefunds(Collection<UUID> orderIds);

    /** By order: what the seller got, together with the commission. */
    Map<UUID, Sold> findSales(Collection<UUID> orderIds);

    record Charged(BigDecimal amount, PaymentStatus status, Instant changedAt) {
    }

    record PaidBack(BigDecimal amount, RefundStatus status, Instant changedAt) {
    }

    record Sold(BigDecimal amount, Instant bookedAt) {
    }
}
