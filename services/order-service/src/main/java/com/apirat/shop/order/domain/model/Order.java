package com.apirat.shop.order.domain.model;

import com.apirat.shop.order.domain.exception.BusinessConflictException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * The part of a checkout that one shop fulfils. {@code delivery} is null for orders from before customers could choose.
 * {@code shipment} is null until it is shipped, and for orders that were
 * shipped before sellers had to tell how. {@code returnRequest} is null unless the customer asked for a return,
 * {@code exchange} unless they asked for another variant, and {@code gift} unless the goods are a present, and
 * {@code cash} unless it is paid on delivery. The items are
 * always those that were bought, also after an exchange.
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
        BigDecimal pointsDiscount,
        BigDecimal total,
        ShippingAddress shippingAddress,
        Delivery delivery,
        Shipment shipment,
        ReturnRequest returnRequest,
        Exchange exchange,
        Gift gift,
        Cash cash,
        Instant createdAt,
        Instant statusChangedAt,
        List<OrderItem> items) {

    /**
     * Asks to return some units of this order: {@code wanted} says how many of each variant, and nothing means all of
     * them. The customer gets back what they paid for these units, that is with their share of the discount. The
     * delivery is refunded only when everything goes back. Points that were used come back as points, and what is left
     * of a point as money.
     */
    public ReturnRequest requestReturn(
            Map<UUID, Integer> wanted,
            String reason,
            boolean refundToWallet,
            String simulatedRefundOutcome,
            Instant now) {
        Map<UUID, Integer> bought = items.stream().collect(Collectors.toMap(OrderItem::variantId, OrderItem::quantity));
        Map<UUID, Integer> returned = wanted.isEmpty() ? bought : wanted;
        returned.forEach((variantId, quantity) -> {
            if (quantity < 1 || quantity > bought.getOrDefault(variantId, 0)) {
                throw new BusinessConflictException("return-items-invalid", "The order does not have these units");
            }
        });
        BigDecimal itemsAmount = items.stream()
                .map(item -> item.priceOf(returned.getOrDefault(item.variantId(), 0)))
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal pointsBack = returned.equals(bought)
                ? pointsDiscount
                : pointsDiscount.multiply(itemsAmount).divide(subtotal, 0, RoundingMode.DOWN);
        BigDecimal refund = returned.equals(bought)
                ? total
                : subtotal.subtract(productDiscount)
                        .multiply(itemsAmount)
                        .divide(subtotal, 2, RoundingMode.HALF_UP)
                        .subtract(pointsBack);
        if (refund.signum() == 0) {
            throw new BusinessConflictException("return-worth-nothing", "Nothing was paid for these units");
        }
        return new ReturnRequest(
                reason,
                refundToWallet,
                simulatedRefundOutcome,
                null,
                null,
                now,
                items.stream()
                        .filter(item -> returned.containsKey(item.variantId()))
                        .map(item -> new ReturnItem(item.variantId(), returned.get(item.variantId()), 0))
                        .toList(),
                itemsAmount,
                refund,
                pointsBack.intValueExact(),
                null,
                null);
    }

    /** The variant that the customer has now instead of the one they bought. */
    public UUID variantAtCustomer(UUID boughtVariantId) {
        boolean exchanged = exchange != null
                && exchange.status() == Exchange.Status.SHIPPED
                && exchange.variantId().equals(boughtVariantId);
        return exchanged ? exchange.replacementVariantId() : boughtVariantId;
    }

    /** True from the moment the seller, an admin or the clock agreed to the return. */
    public boolean returnAccepted() {
        return returnRequest != null && refundStatus != null;
    }

    /** For the products that the customer paid for and keeps. */
    public int pointsEarned() {
        BigDecimal paid = subtotal.subtract(productDiscount).subtract(pointsDiscount);
        return Quote.pointsFor(returnAccepted() ? paid.subtract(returnRequest.refundAmount()) : paid);
    }

    public boolean returnsEverything() {
        return returnRequest != null && items.stream().allMatch(item -> returnedQuantity(item) == item.quantity());
    }

    /** How many units of an item the customer wants to return, or returned. */
    public int returnedQuantity(OrderItem item) {
        return returnRequest == null
                ? 0
                : returnRequest.items().stream()
                        .filter(returned -> returned.variantId().equals(item.variantId()))
                        .mapToInt(ReturnItem::quantity)
                        .sum();
    }

    public Order withItems(List<OrderItem> newItems, List<ReturnItem> returnedItems) {
        return new Order(
                id,
                checkoutId,
                customerKeycloakSub,
                shopId,
                shopName,
                sellerKeycloakSub,
                status,
                cancelReason,
                refundStatus,
                subtotal,
                shippingFee,
                productDiscount,
                shippingDiscount,
                pointsDiscount,
                total,
                shippingAddress,
                delivery,
                shipment,
                returnRequest == null ? null : returnRequest.withItems(returnedItems),
                exchange,
                gift,
                cash,
                createdAt,
                statusChangedAt,
                newItems);
    }
}
