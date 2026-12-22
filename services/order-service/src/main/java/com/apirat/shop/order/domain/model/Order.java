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
        UUID shopId,
        String shopName,
        String sellerKeycloakSub,
        OrderStatus status,
        BigDecimal subtotal,
        BigDecimal shippingFee,
        BigDecimal total,
        Instant createdAt,
        List<OrderItem> items
) {
}
