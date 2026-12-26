package com.apirat.shop.order.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

class BundleTest {

    private static final UUID SHOP = UUID.randomUUID();
    private static final UUID SHIRT = UUID.randomUUID();
    private static final UUID MUG = UUID.randomUUID();
    private static final UUID HAT = UUID.randomUUID();

    @Test
    void enoughUnitsLowerThePriceOfAllOfThem() {
        Bundle two = quantity(2, 10, SHIRT);
        PricedLine red = line(SHIRT, "99.95", 1);
        assertThat(discounts(List.of(two), red, line(MUG, "50.00", 5))).containsExactly("0", "0");
        // Whichever variants they are; each line is rounded on its own
        assertThat(discounts(List.of(two), red, line(SHIRT, "10.00", 2))).containsExactly("10.00", "2.00");
        assertThat(discounts(List.of(quantity(3, 10)), red, line(MUG, "50.00", 2)))
                .containsExactly("10.00", "10.00");
    }

    @Test
    void aSetCountsAsOftenAsItIsCompleteAndTakesTheDearestVariants() {
        Bundle set = set(20, SHIRT, MUG);
        assertThat(discounts(List.of(set), line(SHIRT, "100.00", 3))).containsExactly("0");
        assertThat(discounts(List.of(set), line(SHIRT, "100.00", 2), line(SHIRT, "150.00", 1), line(MUG, "50.00", 2)))
                .containsExactly("20.00", "30.00", "20.00");
    }

    @Test
    void aProductCountsOnlyInTheBundleThatSavesMost() {
        Bundle all = quantity(2, 5);
        Bundle set = set(20, SHIRT, MUG);
        // The set takes off 30.00, all together would be 17.50; the hats are left for the other one
        assertThat(discounts(
                        List.of(all, set), line(SHIRT, "100.00", 1), line(MUG, "50.00", 1), line(HAT, "100.00", 2)))
                .containsExactly("20.00", "10.00", "10.00");
        // A single hat is not enough for it
        assertThat(discounts(
                        List.of(all, set), line(SHIRT, "100.00", 1), line(MUG, "50.00", 1), line(HAT, "100.00", 1)))
                .containsExactly("20.00", "10.00", "0");
    }

    @Test
    void otherShopsAreNotTouched() {
        PricedLine foreign = new PricedLine(variant(UUID.randomUUID(), SHIRT, "100.00"), 2);
        assertThat(discounts(List.of(quantity(2, 10), quantity(2, 10, SHIRT)), foreign))
                .containsExactly("0");
        assertThat(quantity(3, 10).missing(List.of(foreign))).isZero();
    }

    @Test
    void tellsWhatIsMissing() {
        Bundle three = quantity(3, 10, SHIRT);
        Bundle set = set(20, SHIRT, MUG, HAT);
        assertThat(three.missing(List.of(line(SHIRT, "100.00", 1)))).isEqualTo(2);
        assertThat(set.missing(List.of(line(SHIRT, "100.00", 4)))).isEqualTo(2);
        assertThat(three.missing(List.of(line(MUG, "100.00", 1)))).isZero();
        // No reason to advertise a bundle for what is cheaper already
        List<PricedLine> priced = Bundle.apply(List.of(quantity(2, 10)), List.of(line(SHIRT, "100.00", 2)));
        assertThat(three.missing(priced)).isZero();
    }

    @Test
    void theQuoteSaysWhatEachBundleTookOff() {
        Bundle shirts = quantity(2, 10, SHIRT);
        Bundle set = set(20, MUG, HAT);
        List<PricedLine> priced = Bundle.apply(
                List.of(shirts, set),
                List.of(
                        line(SHIRT, "100.00", 1),
                        line(SHIRT, "50.00", 1),
                        line(MUG, "50.00", 1),
                        line(HAT, "100.00", 1)));
        Quote quote = Quote.of(ShopLines.group(priced, ShippingZone.BANGKOK_AREA, Map.of(), Set.of()), List.of());
        assertThat(quote.bundles())
                .extracting(PricedLine.BundleShare::bundleId, PricedLine.BundleShare::discount)
                .containsExactly(tuple(shirts.id(), new BigDecimal("15.00")), tuple(set.id(), new BigDecimal("30.00")));
        assertThat(quote.grandTotal()).isEqualByComparingTo("255.00");
        // One point for every whole 100.00
        assertThat(quote.pointsEarned()).isEqualTo(2);
    }

    private static List<String> discounts(List<Bundle> bundles, PricedLine... lines) {
        return Bundle.apply(bundles, List.of(lines)).stream()
                .map(line -> line.discount().toString())
                .toList();
    }

    private static Bundle quantity(int units, int percent, UUID... products) {
        return bundle(BundleKind.QUANTITY, units, percent, products);
    }

    private static Bundle set(int percent, UUID... products) {
        return bundle(BundleKind.SET, null, percent, products);
    }

    private static Bundle bundle(BundleKind kind, Integer units, int percent, UUID... products) {
        return new Bundle(
                UUID.randomUUID(),
                SHOP,
                "seller",
                "Together",
                kind,
                Stream.of(products).toList(),
                units,
                percent,
                null,
                Instant.MAX,
                true,
                Instant.EPOCH);
    }

    private static PricedLine line(UUID product, String price, int quantity) {
        return new PricedLine(variant(SHOP, product, price), quantity);
    }

    private static VariantSnapshot variant(UUID shop, UUID product, String price) {
        return new VariantSnapshot(
                UUID.randomUUID(),
                product,
                "slug",
                "Product",
                "",
                "SKU",
                new BigDecimal(price),
                null,
                shop,
                "Shop",
                100,
                List.of(new ShippingOption(
                        Carrier.OTHER, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO)),
                null,
                "seller",
                true,
                false,
                null,
                null,
                null,
                null);
    }
}
