package com.apirat.shop.order.domain.model;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;

/**
 * One purchase with one payment, split into one order per shop.
 */
public record Checkout(
        UUID id,
        String customerKeycloakSub,
        OrderStatus status,
        CancelReason cancelReason,
        BigDecimal merchandiseTotal,
        BigDecimal shippingTotal,
        BigDecimal grandTotal,
        ShippingAddress shippingAddress,
        Instant paymentExpiresAt,
        Instant createdAt,
        List<Order> orders
) {

    public static Checkout place(
            String customerKeycloakSub,
            List<PricedLine> lines,
            ShippingAddress shippingAddress,
            Instant now
    ) {
        UUID checkoutId = UUID.randomUUID();
        List<Order> orders = ShopLines.group(lines).stream()
                .map(shop -> new Order(
                        UUID.randomUUID(),
                        checkoutId,
                        customerKeycloakSub,
                        shop.shopId(),
                        shop.shopName(),
                        shop.sellerKeycloakSub(),
                        OrderStatus.PENDING_STOCK,
                        null,
                        null,
                        shop.subtotal(),
                        shop.shippingFee(),
                        shop.subtotal().add(shop.shippingFee()),
                        shippingAddress,
                        now,
                        now,
                        shop.lines().stream().map(OrderItem::snapshot).toList()))
                .toList();
        return new Checkout(
                checkoutId,
                customerKeycloakSub,
                OrderStatus.PENDING_STOCK,
                null,
                sum(orders, Order::subtotal),
                sum(orders, Order::shippingFee),
                sum(orders, Order::total),
                shippingAddress,
                null,
                now,
                orders);
    }

    public List<CartLine> lines() {
        return orders.stream()
                .flatMap(order -> order.items().stream())
                .map(item -> new CartLine(item.variantId(), item.quantity()))
                .toList();
    }

    private static BigDecimal sum(List<Order> orders, Function<Order, BigDecimal> amount) {
        return orders.stream().map(amount).reduce(BigDecimal.ZERO, BigDecimal::add);
    }
}
