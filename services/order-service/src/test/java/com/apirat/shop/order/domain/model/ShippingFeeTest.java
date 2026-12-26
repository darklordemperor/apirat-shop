package com.apirat.shop.order.domain.model;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class ShippingFeeTest {

    private static final UUID SHOP = UUID.randomUUID();
    private static final ShippingOption USUAL = option(Carrier.THAILAND_POST, "40");
    private static final ShippingOption FAST = option(Carrier.FLASH_EXPRESS, "60");

    @ParameterizedTest
    @CsvSource({
        "10110,BANGKOK_AREA",
        "74000,BANGKOK_AREA",
        "50200,UPCOUNTRY",
        "84000,UPCOUNTRY",
        "84320,REMOTE",
        "95000,REMOTE",
        ",BANGKOK_AREA"
    })
    void thePostalCodeTellsTheZone(String postalCode, ShippingZone zone) {
        assertThat(ShippingZone.of(postalCode)).isEqualTo(zone);
    }

    @ParameterizedTest
    @CsvSource({
        "BANGKOK_AREA,1,40",
        "BANGKOK_AREA,1000,40",
        "BANGKOK_AREA,1001,55",
        "UPCOUNTRY,2500,80",
        "REMOTE,500,90"
    })
    void distanceAndEveryFurtherKilogramCostMore(ShippingZone zone, int grams, BigDecimal fee) {
        assertThat(USUAL.feeFor(zone, grams)).isEqualByComparingTo(fee);
    }

    @Test
    void onlyTheUsualOptionIsFreeFromTheAmountOfTheShop() {
        ShopLines usual = lines("500", Map.of());
        assertThat(usual.shippingFee()).isEqualByComparingTo("0");
        assertThat(usual.shippingFee(FAST)).isEqualByComparingTo("60");
        assertThat(lines("499", Map.of()).shippingFee()).isEqualByComparingTo("40");
        assertThat(lines("500", Map.of(SHOP, Carrier.FLASH_EXPRESS)).shippingFee())
                .isEqualByComparingTo("60");
        assertThat(lines("499", Map.of(SHOP, Carrier.KEX)).shipping()).isEqualTo(USUAL);
    }

    @Test
    void everyUnitIsWeighed() {
        PricedLine line = lines("10", Map.of()).lines().getFirst();
        ShopLines eleven = group(new PricedLine(line.variant(), 11), Map.of());
        assertThat(eleven.weightGrams()).isEqualTo(1100);
        assertThat(eleven.shippingFee()).isEqualByComparingTo("55");
    }

    private static ShopLines lines(String price, Map<UUID, Carrier> carriers) {
        VariantSnapshot variant = new VariantSnapshot(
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
                List.of(USUAL, FAST),
                new BigDecimal("500"),
                "seller",
                true,
                false,
                null,
                null,
                null,
                null);
        return group(new PricedLine(variant, 1), carriers);
    }

    private static ShopLines group(PricedLine line, Map<UUID, Carrier> carriers) {
        return ShopLines.group(List.of(line), ShippingZone.BANGKOK_AREA, carriers, Set.of())
                .getFirst();
    }

    private static ShippingOption option(Carrier carrier, String fee) {
        return new ShippingOption(
                carrier, new BigDecimal(fee), BigDecimal.TEN, new BigDecimal("50"), new BigDecimal("15"));
    }
}
