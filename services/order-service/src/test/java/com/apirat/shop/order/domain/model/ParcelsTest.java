package com.apirat.shop.order.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class ParcelsTest {

    private static final UUID SHOP = UUID.randomUUID();
    private static final LocalDate LATER = LocalDate.of(2027, 2, 1);

    @Test
    void preOrdersAreSentApartOnlyWhenTheCustomerWantsItAndTheShopHasTheRest() {
        assertThat(shop(false, line("100", null), line("50", LATER)).parcels()).hasSize(1);
        assertThat(shop(true, line("100", null)).parcels()).hasSize(1);
        assertThat(shop(true, line("100", LATER), line("50", LATER.plusDays(3))).parcels())
                .hasSize(1);
        assertThat(shop(true, line("50", LATER), line("100", null), line("70", LATER))
                        .parcels())
                .extracting(ShopLines::subtotal, ShopLines::shipsOn)
                .containsExactly(tuple(new BigDecimal("100"), null), tuple(new BigDecimal("120"), LATER));
    }

    @Test
    void everyParcelHasItsOwnFee() {
        ShopLines together = shop(false, line("300", null), line("250", LATER));
        assertThat(together.shippingFee()).isEqualByComparingTo("0");
        assertThat(together.sentApart(true).shippingFee()).isEqualByComparingTo("80");
        assertThat(shop(true, line("500", null), line("250", LATER)).shippingFee())
                .isEqualByComparingTo("40");
    }

    @ParameterizedTest
    @CsvSource({
        "100,50,0,0",
        "100,50,33.33,40",
        "0.50,1.50,0,1",
        "0.50,1.50,0,50",
        "99.99,0.01,12.34,50",
        "0.01,99.99,99.98,50",
        "10,10,20,50",
        "333.33,166.67,77.77,199"
    })
    void theOrdersOfAShopCostTogetherWhatTheQuoteSays(String now, String later, BigDecimal discount, int points) {
        Quote quote = new Quote(
                        List.of(new Quote.ShopQuote(
                                shop(true, line(later, LATER), line(now, null)),
                                discount,
                                new BigDecimal("33.33"),
                                BigDecimal.ZERO)),
                        List.of())
                .withPoints(points);
        Checkout checkout = Checkout.place("customer", quote, null, null, false, Instant.EPOCH);

        assertThat(checkout.orders()).hasSize(2).allSatisfy(order -> {
            assertThat(order.productDiscount()).isBetween(BigDecimal.ZERO, order.subtotal());
            assertThat(order.shippingDiscount()).isBetween(BigDecimal.ZERO, order.shippingFee());
            assertThat(order.pointsDiscount())
                    .isBetween(BigDecimal.ZERO, order.subtotal().subtract(order.productDiscount()));
            assertThat(order.pointsDiscount().stripTrailingZeros().scale()).isLessThanOrEqualTo(0);
        });
        assertThat(sum(checkout, Order::total)).isEqualByComparingTo(quote.grandTotal());
        assertThat(sum(checkout, Order::shippingFee)).isEqualByComparingTo(quote.shippingTotal());
        assertThat(sum(checkout, Order::productDiscount)).isEqualByComparingTo(quote.productDiscount());
        assertThat(sum(checkout, Order::shippingDiscount)).isEqualByComparingTo(quote.shippingDiscount());
        assertThat(sum(checkout, Order::pointsDiscount)).isEqualByComparingTo(quote.pointsDiscount());
        assertThat(checkout.orders().stream().mapToInt(Order::pointsEarned).sum())
                .isEqualTo(quote.pointsEarned());
    }

    private static BigDecimal sum(Checkout checkout, Function<Order, BigDecimal> amount) {
        return checkout.orders().stream().map(amount).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private static ShopLines shop(boolean apart, PricedLine... lines) {
        return ShopLines.group(List.of(lines), ShippingZone.BANGKOK_AREA, Map.of(), apart ? Set.of(SHOP) : Set.of())
                .getFirst();
    }

    private static PricedLine line(String price, LocalDate shipsOn) {
        ShippingOption option = new ShippingOption(
                Carrier.THAILAND_POST,
                new BigDecimal("40"),
                BigDecimal.TEN,
                new BigDecimal("50"),
                new BigDecimal("15"));
        return new PricedLine(
                new VariantSnapshot(
                        UUID.randomUUID(),
                        UUID.randomUUID(),
                        "slug",
                        "Product",
                        "",
                        "SKU",
                        new BigDecimal(price),
                        null,
                        SHOP,
                        "Shop",
                        100,
                        List.of(option),
                        new BigDecimal("500"),
                        "seller",
                        true,
                        false,
                        null,
                        null,
                        null,
                        shipsOn),
                1);
    }
}
