package com.apirat.shop.order.application.usecase;

import com.apirat.shop.contracts.events.SaleUnitsClaimedEvent;
import com.apirat.shop.order.application.port.SaleClaimRepository;
import com.apirat.shop.order.application.port.SaleClaimRepository.Quota;
import com.apirat.shop.order.domain.exception.BusinessConflictException;
import com.apirat.shop.order.domain.model.Checkout;
import com.apirat.shop.order.domain.model.PricedLine;
import com.apirat.shop.order.domain.model.SaleLimit;
import com.apirat.shop.order.domain.model.ShopLines;
import com.apirat.shop.support.port.EventOutbox;
import java.time.Instant;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Counts the units of limited sales. Call it in the transaction that places or cancels an order, before coupons are
 * touched. Units count from the order on, so nobody loses one while paying; a cancelled order gives them back.
 */
public class SaleClaims {

    private final SaleClaimRepository claims;
    private final EventOutbox outbox;

    public SaleClaims(SaleClaimRepository claims, EventOutbox outbox) {
        this.claims = claims;
        this.outbox = outbox;
    }

    private record Wanted(UUID orderId, UUID productId, SaleLimit limit, int quantity) {}

    void take(Checkout checkout, List<ShopLines> shops) {
        Map<UUID, UUID> orderOfVariant = new HashMap<>();
        checkout.orders()
                .forEach(order -> order.items().forEach(item -> orderOfVariant.put(item.variantId(), order.id())));
        shops.stream()
                .flatMap(shop -> wanted(orderOfVariant, shop.lines()))
                .sorted(Comparator.comparing(wanted -> wanted.productId().toString()))
                .forEach(wanted -> take(checkout, wanted));
    }

    private static Stream<Wanted> wanted(Map<UUID, UUID> orderOfVariant, List<PricedLine> lines) {
        // The variants of a product share the limits, and are in the same order
        Map<UUID, List<PricedLine>> byProduct = lines.stream()
                .filter(line -> line.variant().saleLimit() != null)
                .collect(Collectors.groupingBy(line -> line.variant().productId()));
        return byProduct.entrySet().stream()
                .map(product -> new Wanted(
                        orderOfVariant.get(
                                product.getValue().getFirst().variant().variantId()),
                        product.getKey(),
                        product.getValue().getFirst().variant().saleLimit(),
                        product.getValue().stream()
                                .mapToInt(PricedLine::quantity)
                                .sum()));
    }

    private void take(Checkout checkout, Wanted wanted) {
        SaleLimit limit = wanted.limit();
        Quota quota = claims.claim(wanted.orderId(), wanted.productId(), limit.startsAt(), wanted.quantity());
        if (limit.quantity() != null && quota.claimed() > limit.quantity()) {
            throw new BusinessConflictException("sale-sold-out", "Fewer units are left at the sale price");
        }
        if (limit.perCustomer() != null
                && limit.perCustomer()
                        < claims.countOf(checkout.customerKeycloakSub(), wanted.productId(), limit.startsAt())) {
            throw new BusinessConflictException(
                    "sale-customer-limit", "One customer gets %d units at most".formatted(limit.perCustomer()));
        }
        publish(quota, checkout.createdAt());
    }

    void giveBack(Collection<UUID> orderIds, Instant now) {
        claims.release(orderIds, now).forEach(quota -> publish(quota, now));
    }

    private void publish(Quota quota, Instant now) {
        outbox.append(
                SaleUnitsClaimedEvent.TOPIC,
                "product",
                quota.productId().toString(),
                now,
                new SaleUnitsClaimedEvent(quota.productId(), quota.saleStartsAt(), quota.claimed(), quota.revision()));
    }
}
