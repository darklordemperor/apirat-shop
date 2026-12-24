package com.apirat.shop.order.application.port;

import java.math.BigDecimal;
import java.util.UUID;

/** What sellers get for their orders, without the commission of the platform. */
public interface SellerEarnings {

    /** What the seller gets for one order. */
    Earnings ofOrder(UUID orderId, BigDecimal commissionRate);

    /** The same for all orders of a seller that are paid but not completed yet. */
    Earnings pendingOf(String sellerKeycloakSub, BigDecimal commissionRate);

    /** {@code commission} is already taken off {@code sellerAmount}. */
    record Earnings(BigDecimal sellerAmount, BigDecimal commission) {
    }
}
