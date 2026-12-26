package com.apirat.shop.order.domain.model;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * One purchase with one payment, or cash for each parcel, split into one order per shop, or two where pre-orders are sent apart. {@code gift} is
 * null unless the goods are a present.
 */
public record Checkout(
        UUID id,
        String customerKeycloakSub,
        OrderStatus status,
        CancelReason cancelReason,
        BigDecimal merchandiseTotal,
        BigDecimal shippingTotal,
        BigDecimal productDiscount,
        BigDecimal shippingDiscount,
        BigDecimal pointsDiscount,
        BigDecimal grandTotal,
        ShippingAddress shippingAddress,
        Gift gift,
        boolean cashOnDelivery,
        Instant paymentExpiresAt,
        Instant createdAt,
        List<Order> orders) {

    public static Checkout place(
            String customerKeycloakSub,
            Quote quote,
            ShippingAddress shippingAddress,
            Gift gift,
            boolean cashOnDelivery,
            Instant now) {
        UUID checkoutId = UUID.randomUUID();
        List<Order> orders = quote.shops().stream()
                .flatMap(shop -> shop.parcels().stream())
                .map(shop -> new Order(
                        UUID.randomUUID(),
                        checkoutId,
                        customerKeycloakSub,
                        shop.lines().shopId(),
                        shop.lines().shopName(),
                        shop.lines().sellerKeycloakSub(),
                        OrderStatus.PENDING_STOCK,
                        null,
                        null,
                        shop.lines().subtotal(),
                        shop.lines().shippingFee(),
                        shop.productDiscount(),
                        shop.shippingDiscount(),
                        shop.pointsDiscount(),
                        shop.total(),
                        shippingAddress,
                        new Delivery(
                                shop.lines().shipping().carrier(),
                                shop.lines().weightGrams(),
                                shop.lines().shipsOn()),
                        null,
                        null,
                        null,
                        gift,
                        cashOnDelivery ? new Cash(null) : null,
                        now,
                        now,
                        shop.lines().lines().stream().map(OrderItem::snapshot).toList()))
                .toList();
        return new Checkout(
                checkoutId,
                customerKeycloakSub,
                OrderStatus.PENDING_STOCK,
                null,
                quote.merchandiseTotal(),
                quote.shippingTotal(),
                quote.productDiscount(),
                quote.shippingDiscount(),
                quote.pointsDiscount(),
                quote.grandTotal(),
                shippingAddress,
                gift,
                cashOnDelivery,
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
}
