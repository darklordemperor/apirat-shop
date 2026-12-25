package com.apirat.shop.order.domain.model;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * The lines bought from one shop, which are sent with one of the options of that shop. The usual option, its first,
 * costs nothing from the amount that the shop has set. Coupons do not count against that amount. {@code apart}: the
 * customer wants what the shop has now, and pre-orders later, see {@link #parcels}.
 */
public record ShopLines(
        UUID shopId, List<PricedLine> lines, ShippingZone zone, ShippingOption shipping, boolean apart) {

    /** For where nobody chose yet. */
    public static List<ShopLines> group(List<PricedLine> lines) {
        return group(lines, ShippingZone.BANGKOK_AREA, Map.of(), Set.of());
    }

    /**
     * Groups by shop, keeping the order in which shops and lines first appear. {@code carriers} is by shop; a shop
     * without a choice, or that does not offer it, uses its usual one. {@code apart} are shops too.
     */
    public static List<ShopLines> group(
            List<PricedLine> lines, ShippingZone zone, Map<UUID, Carrier> carriers, Set<UUID> apart) {
        return lines.stream()
                .collect(
                        Collectors.groupingBy(line -> line.variant().shopId(), LinkedHashMap::new, Collectors.toList()))
                .entrySet()
                .stream()
                .map(entry -> new ShopLines(
                        entry.getKey(),
                        entry.getValue(),
                        zone,
                        option(entry.getValue(), carriers.get(entry.getKey())),
                        apart.contains(entry.getKey())))
                .toList();
    }

    private static ShippingOption option(List<PricedLine> lines, Carrier carrier) {
        List<ShippingOption> options = lines.getFirst().variant().shippingOptions();
        return options.stream()
                .filter(option -> option.carrier() == carrier)
                .findFirst()
                .orElse(options.getFirst());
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

    /** Whether the shop has only a part of it now. */
    public boolean canSendApart() {
        return shipsOn() != null
                && lines.stream().anyMatch(line -> line.variant().preorderShipsOn() == null);
    }

    /** Each becomes an order: it has its own fee, and only its own products count for free shipping. */
    public List<ShopLines> parcels() {
        if (!apart || !canSendApart()) {
            return List.of(this);
        }
        Map<Boolean, List<PricedLine>> later = lines.stream()
                .collect(Collectors.partitioningBy(line -> line.variant().preorderShipsOn() != null));
        return Stream.of(false, true)
                .map(preorder -> new ShopLines(shopId, later.get(preorder), zone, shipping, false))
                .toList();
    }

    public ShopLines sentApart(boolean wanted) {
        return new ShopLines(shopId, lines, zone, shipping, wanted);
    }

    public BigDecimal shippingFee() {
        return shippingFee(shipping);
    }

    /** What sending all of it would cost with an option of the shop. */
    public BigDecimal shippingFee(ShippingOption option) {
        List<ShopLines> parcels = parcels();
        if (parcels.size() > 1) {
            return parcels.stream().map(parcel -> parcel.shippingFee(option)).reduce(BigDecimal.ZERO, BigDecimal::add);
        }
        BigDecimal freeFrom = freeShippingFrom();
        boolean free = freeFrom != null
                && subtotal().compareTo(freeFrom) >= 0
                && option.equals(shippingOptions().getFirst());
        return free ? BigDecimal.ZERO.setScale(2) : option.feeFor(zone, weightGrams());
    }

    public List<ShippingOption> shippingOptions() {
        return lines.getFirst().variant().shippingOptions();
    }

    public int weightGrams() {
        return lines.stream()
                .mapToInt(line -> line.variant().weightGrams() * line.quantity())
                .sum();
    }

    /** The last product decides. Null when the shop has all of them. */
    public LocalDate shipsOn() {
        return lines.stream()
                .map(line -> line.variant().preorderShipsOn())
                .filter(Objects::nonNull)
                .max(Comparator.naturalOrder())
                .orElse(null);
    }

    /** Null when the shop never sends for free. */
    public BigDecimal freeShippingFrom() {
        return lines.getFirst().variant().freeShippingFrom();
    }

    public BigDecimal subtotal() {
        return lines.stream().map(PricedLine::total).reduce(BigDecimal.ZERO, BigDecimal::add);
    }
}
