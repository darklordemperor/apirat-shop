package com.apirat.shop.order.domain.model;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * The lines bought from one shop, which pay that shop's flat shipping fee once, or nothing from the amount that the shop
 * has set. Coupons do not count against that amount.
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
        BigDecimal freeFrom = freeShippingFrom();
        return freeFrom != null && subtotal().compareTo(freeFrom) >= 0
                ? BigDecimal.ZERO.setScale(2)
                : regularShippingFee();
    }

    public BigDecimal regularShippingFee() {
        return lines.getFirst().variant().shippingFee();
    }

    /** Null when the shop never sends for free. */
    public BigDecimal freeShippingFrom() {
        return lines.getFirst().variant().freeShippingFrom();
    }

    public BigDecimal subtotal() {
        return lines.stream().map(PricedLine::total).reduce(BigDecimal.ZERO, BigDecimal::add);
    }
}
