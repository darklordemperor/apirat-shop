package com.apirat.shop.order.domain.model;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * The part of a checkout that one shop fulfils. {@code shipment} is null until it is shipped, and for orders that were
 * shipped before sellers had to tell how. {@code returnRequest} is null unless the customer asked for a return.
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
        Shipment shipment,
        ReturnRequest returnRequest,
        Instant createdAt,
        Instant statusChangedAt,
        List<OrderItem> items
) {

    public Order withItems(List<OrderItem> newItems) {
        return new Order(id, checkoutId, customerKeycloakSub, shopId, shopName, sellerKeycloakSub, status, cancelReason,
                refundStatus, subtotal, shippingFee, productDiscount, shippingDiscount, total, shippingAddress, shipment,
                returnRequest, createdAt, statusChangedAt, newItems);
    }
}
