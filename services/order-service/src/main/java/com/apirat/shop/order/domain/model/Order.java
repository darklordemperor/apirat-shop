package com.apirat.shop.order.domain.model;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * The part of a checkout that one shop fulfils.
 */
public record Order(
        UUID id,
        UUID checkoutId,
        String customerKeycloakSub,
        UUID shopId,
        String shopName,
        String sellerKeycloakSub,
        OrderStatus status,
        CancelReason cancelReason,
        RefundStatus refundStatus,
        BigDecimal subtotal,
        BigDecimal shippingFee,
        BigDecimal productDiscount,
        BigDecimal shippingDiscount,
        BigDecimal total,
        ShippingAddress shippingAddress,
        Instant createdAt,
        Instant statusChangedAt,
        List<OrderItem> items
) {
}
