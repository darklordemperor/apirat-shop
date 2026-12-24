package com.apirat.shop.order.domain.model;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * The lines bought from one shop, which are sent together with one of the options of that shop. The usual option, its
 * first, costs nothing from the amount that the shop has set. Coupons do not count against that amount.
 */
public record ShopLines(UUID shopId, List<PricedLine> lines, ShippingZone zone, ShippingOption shipping) {

    /** For where nobody chose yet. */
    public static List<ShopLines> group(List<PricedLine> lines) {
        return group(lines, ShippingZone.BANGKOK_AREA, Map.of());
    }

    /**
     * Groups by shop, keeping the order in which shops and lines first appear. {@code carriers} is by shop; a shop
     * without a choice, or that does not offer it, uses its usual one.
     */
    public static List<ShopLines> group(List<PricedLine> lines, ShippingZone zone, Map<UUID, Carrier> carriers) {
        return lines.stream()
                .collect(Collectors.groupingBy(
                        line -> line.variant().shopId(), LinkedHashMap::new, Collectors.toList()))
                .entrySet().stream()
                .map(entry -> new ShopLines(entry.getKey(), entry.getValue(), zone,
                        option(entry.getValue(), carriers.get(entry.getKey()))))
                .toList();
    }

    private static ShippingOption option(List<PricedLine> lines, Carrier carrier) {
        List<ShippingOption> options = lines.getFirst().variant().shippingOptions();
        return options.stream().filter(option -> option.carrier() == carrier).findFirst().orElse(options.getFirst());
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
        return shippingFee(shipping);
    }

    /** What this order would cost with an option of the shop. */
    public BigDecimal shippingFee(ShippingOption option) {
        BigDecimal freeFrom = freeShippingFrom();
        boolean free = freeFrom != null && subtotal().compareTo(freeFrom) >= 0
                && option.equals(shippingOptions().getFirst());
        return free ? BigDecimal.ZERO.setScale(2) : option.feeFor(zone, weightGrams());
    }

    public List<ShippingOption> shippingOptions() {
        return lines.getFirst().variant().shippingOptions();
    }

    public int weightGrams() {
        return lines.stream().mapToInt(line -> line.variant().weightGrams() * line.quantity()).sum();
    }

    /** Everything is sent together, so the last product decides. Null when the shop has all of them. */
    public LocalDate shipsOn() {
        return lines.stream().map(line -> line.variant().preorderShipsOn()).filter(Objects::nonNull)
                .max(Comparator.naturalOrder()).orElse(null);
    }

    /** Null when the shop never sends for free. */
    public BigDecimal freeShippingFrom() {
        return lines.getFirst().variant().freeShippingFrom();
    }

    public BigDecimal subtotal() {
        return lines.stream().map(PricedLine::total).reduce(BigDecimal.ZERO, BigDecimal::add);
    }
}
