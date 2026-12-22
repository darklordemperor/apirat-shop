package com.apirat.shop.order.presentation;

import com.apirat.shop.order.domain.model.CancelReason;
import com.apirat.shop.order.domain.model.Order;
import com.apirat.shop.order.domain.model.OrderItem;
import com.apirat.shop.order.domain.model.OrderStatus;
import com.apirat.shop.order.domain.model.RefundStatus;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record OrderResponse(
        UUID id,
        UUID checkoutId,
        UUID shopId,
        String shopName,
        OrderStatus status,
        CancelReason cancelReason,
        RefundStatus refundStatus,
        BigDecimal subtotal,
        BigDecimal shippingFee,
        BigDecimal productDiscount,
        BigDecimal shippingDiscount,
        BigDecimal total,
        Instant createdAt,
        List<OrderItem> items
) {
    static OrderResponse from(Order order) {
        return new OrderResponse(order.id(), order.checkoutId(), order.shopId(), order.shopName(), order.status(),
                order.cancelReason(), order.refundStatus(), order.subtotal(), order.shippingFee(),
                order.productDiscount(), order.shippingDiscount(), order.total(), order.createdAt(), order.items());
    }
}
