package com.apirat.shop.order.domain.model;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Lowers the price of products that are bought together from one shop. The shop pays for it, so it counts as a lower
 * price everywhere: coupons, free shipping, the commission and refunds all start from what is left.
 * {@code productIds} is empty for all products of the shop. {@code minQuantity} is null for a {@link BundleKind#SET},
 * {@code startsAt} is optional.
 */
public record Bundle(
        UUID id,
        UUID shopId,
        String sellerKeycloakSub,
        String name,
        BundleKind kind,
        List<UUID> productIds,
        Integer minQuantity,
        int percent,
        Instant startsAt,
        Instant expiresAt,
        boolean active,
        Instant createdAt) {

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);
    private static final int MONEY_SCALE = 2;

    /**
     * Prices the lines with the bundles that save most. A product counts in one bundle only: the one that takes most
     * off goes first, and the others share what it left.
     */
    public static List<PricedLine> apply(List<Bundle> bundles, List<PricedLine> lines) {
        Map<UUID, PricedLine.BundleShare> shares = new HashMap<>();
        Set<UUID> taken = new HashSet<>();
        while (true) {
            List<PricedLine> left = lines.stream()
                    .filter(line -> !taken.contains(line.variant().productId()))
                    .toList();
            Bundle best = null;
            Map<UUID, BigDecimal> bestDiscounts = Map.of();
            for (Bundle bundle : bundles) {
                Map<UUID, BigDecimal> discounts = bundle.discounts(left);
                if (sum(discounts).compareTo(sum(bestDiscounts)) > 0) {
                    best = bundle;
                    bestDiscounts = discounts;
                }
            }
            if (best == null) {
                break;
            }
            for (PricedLine line : left) {
                BigDecimal discount = bestDiscounts.get(line.variant().variantId());
                if (discount != null) {
                    shares.put(
                            line.variant().variantId(), new PricedLine.BundleShare(best.id(), best.name(), discount));
                }
                if (best.covers(line)) {
                    taken.add(line.variant().productId());
                }
            }
        }
        return lines.stream()
                .map(line -> new PricedLine(
                        line.variant(),
                        line.quantity(),
                        shares.get(line.variant().variantId())))
                .toList();
    }

    /**
     * How many units, or for a set how many products, are still missing for this bundle. Zero when it applies, and
     * also when the lines have nothing to do with it or got their price from another one.
     */
    public int missing(List<PricedLine> lines) {
        List<PricedLine> covered = lines.stream().filter(this::covers).toList();
        if (covered.isEmpty() || covered.stream().anyMatch(line -> line.share() != null)) {
            return 0;
        }
        int needed = kind == BundleKind.SET ? productIds.size() : minQuantity;
        int present = kind == BundleKind.SET ? units(covered).size() : totalUnits(covered);
        return Math.max(0, needed - present);
    }

    public boolean covers(UUID productId) {
        return productIds.isEmpty() || productIds.contains(productId);
    }

    private boolean covers(PricedLine line) {
        return line.variant().shopId().equals(shopId) && covers(line.variant().productId());
    }

    /** What this bundle takes off each line, by variant. Empty when it does not apply. */
    private Map<UUID, BigDecimal> discounts(List<PricedLine> lines) {
        List<PricedLine> covered = lines.stream().filter(this::covers).toList();
        Map<UUID, BigDecimal> discounts = new HashMap<>();
        if (kind == BundleKind.QUANTITY) {
            if (totalUnits(covered) >= minQuantity) {
                covered.forEach(line -> put(discounts, line, line.quantity()));
            }
            return discounts;
        }
        Map<UUID, Integer> units = units(covered);
        if (units.size() < productIds.size()) {
            return discounts;
        }
        int sets = units.values().stream().mapToInt(Integer::intValue).min().orElse(0);
        Map<UUID, Integer> left = new HashMap<>();
        // Of a product in several variants, the dearest units belong to the sets
        covered.stream()
                .sorted(Comparator.comparing((PricedLine line) -> line.variant().price())
                        .reversed())
                .forEach(line -> {
                    int open = left.getOrDefault(line.variant().productId(), sets);
                    int used = Math.min(open, line.quantity());
                    left.put(line.variant().productId(), open - used);
                    put(discounts, line, used);
                });
        return discounts;
    }

    private void put(Map<UUID, BigDecimal> discounts, PricedLine line, int units) {
        BigDecimal discount = line.variant()
                .price()
                .multiply(BigDecimal.valueOf((long) units * percent))
                .divide(HUNDRED, MONEY_SCALE, RoundingMode.HALF_UP);
        if (discount.signum() > 0) {
            discounts.put(line.variant().variantId(), discount);
        }
    }

    private static int totalUnits(List<PricedLine> lines) {
        return lines.stream().mapToInt(PricedLine::quantity).sum();
    }

    /** By product. */
    private static Map<UUID, Integer> units(List<PricedLine> lines) {
        return lines.stream()
                .collect(Collectors.groupingBy(
                        line -> line.variant().productId(), Collectors.summingInt(PricedLine::quantity)));
    }

    private static BigDecimal sum(Map<UUID, BigDecimal> discounts) {
        return discounts.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add);
    }
}
