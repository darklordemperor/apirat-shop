package com.apirat.shop.order.domain.model;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * The lines bought from one shop, which pay that shop's flat shipping fee once.
 */
public record ShopLines(UUID shopId, List<PricedLine> lines) {

    /** Groups by shop, keeping the order in which shops and lines first appear. */
    public static List<ShopLines> group(List<PricedLine> lines) {
        return lines.stream()
                .collect(Collectors.groupingBy(
                        line -> line.variant().shopId(), LinkedHashMap::new, Collectors.toList()))
                .entrySet().stream()
                .map(entry -> new ShopLines(entry.getKey(), entry.getValue()))
                .toList();
    }

    public String shopName() {
        return lines.getFirst().variant().shopName();
    }

    public String sellerKeycloakSub() {
        return lines.getFirst().variant().sellerKeycloakSub();
    }

    /** Whether the shop belongs to Apirat Mall. */
    public boolean mall() {
        return lines.getFirst().variant().mall();
    }

    public BigDecimal shippingFee() {
        return lines.getFirst().variant().shippingFee();
    }

    public BigDecimal subtotal() {
        return lines.stream().map(PricedLine::total).reduce(BigDecimal.ZERO, BigDecimal::add);
    }
}
