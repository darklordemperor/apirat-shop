package com.apirat.shop.catalog.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.apirat.shop.catalog.domain.exception.InvalidProductException;
import com.apirat.shop.catalog.domain.model.ProductDraft.VariantDraft;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ProductTest {

    private static final Instant NOW = Instant.parse("2026-12-22T00:00:00Z");
    private static final OptionGroup COLOR = new OptionGroup("Color", List.of("Black", "White"));

    @Test
    void revisionKeepsVariantIdForUnchangedCombination() {
        Product original = Product.create(
                UUID.randomUUID(),
                draft("Keyboard", List.of(COLOR), variant("K-B", "100", "Black"), variant("K-W", "100", "White")),
                NOW);

        OptionGroup moreColors = new OptionGroup("Color", List.of("White", "Red"));
        Product revised = original.revise(
                draft("Renamed", List.of(moreColors), variant("K-W2", "120.5", "White"), variant("K-R", "130", "Red")),
                NOW.plusSeconds(5));

        assertThat(revised.slug()).isEqualTo(original.slug()).startsWith("keyboard-");
        assertThat(revised.version()).isEqualTo(1);
        assertThat(revised.variants().getFirst().id())
                .isEqualTo(original.variants().get(1).id());
        assertThat(revised.variants().getFirst().price()).isEqualTo(new BigDecimal("120.50"));
        assertThat(revised.variantsAddedSince(original))
                .extracting(ProductVariant::sku)
                .containsExactly("K-R");
    }

    @Test
    void thaiNameGetsReadableFallbackSlug() {
        Product product = Product.create(UUID.randomUUID(), draft("เสื้อผ้าลินิน", List.of(), variant("S", "1")), NOW);
        assertThat(product.slug()).matches("product-[0-9a-f]{8}");
    }

    @Test
    void rejectsInconsistentVariants() {
        assertInvalid(List.of(), variant("A", "1"), variant("B", "1"));
        assertInvalid(List.of(COLOR));
        assertInvalid(List.of(COLOR), variant("A", "1"));
        assertInvalid(List.of(COLOR), variant("A", "1", "Green"));
        assertInvalid(List.of(COLOR), variant("A", "1", "Black"), variant("B", "1", "Black"));
        assertInvalid(List.of(COLOR), variant("A", "1", "Black"), variant("a", "1", "White"));
        assertInvalid(List.of(), variant("A", "0"));
        assertInvalid(List.of(), variant("A", "1.005"));
        assertInvalid(List.of(new OptionGroup("Size", List.of("S", "s"))), variant("A", "1", "S"));
        assertInvalid(List.of(COLOR, new OptionGroup("color", List.of("X"))), variant("A", "1", "Black", "X"));
    }

    @Test
    void salePricesCountOnlyDuringTheSale() {
        Sale sale = new Sale(NOW, NOW.plusSeconds(60), null, null);
        Product product = Product.create(
                UUID.randomUUID(),
                saleDraft(sale, reduced("B", "100", "79.5", "Black"), variant("W", "90", "White")),
                NOW);
        ProductVariant black = product.variants().getFirst();

        assertThat(product.priceAt(black, NOW.minusMillis(1))).isEqualByComparingTo("100");
        assertThat(product.priceAt(black, NOW)).isEqualByComparingTo("79.50");
        assertThat(product.lowestPriceAt(NOW)).isEqualByComparingTo("79.50");
        assertThat(product.priceAt(product.variants().getLast(), NOW)).isEqualByComparingTo("90");
        assertThat(product.priceAt(black, NOW.plusSeconds(60))).isEqualByComparingTo("100");
        assertThat(product.lowestPriceAt(NOW.plusSeconds(60))).isEqualByComparingTo("90");
    }

    @Test
    void rejectsSalesThatMakeNoSense() {
        Sale sale = new Sale(NOW, NOW.plusSeconds(60), null, null);
        assertInvalidSale(sale, variant("A", "100"));
        assertInvalidSale(null, reduced("A", "100", "90"));
        assertInvalidSale(new Sale(NOW, NOW.plusSeconds(60), 0, null), reduced("A", "100", "90"));
        assertInvalidSale(sale, reduced("A", "100", "100"));
        assertInvalidSale(sale, reduced("A", "100", "0"));
        assertInvalidSale(sale, reduced("A", "100", "9.999"));
        assertInvalidSale(new Sale(NOW, NOW, null, null), reduced("A", "100", "90"));
    }

    private static void assertInvalidSale(Sale sale, VariantDraft variant) {
        assertThatThrownBy(() -> new ProductDraft(
                        "Name", "Text", UUID.randomUUID(), List.of(), List.of(variant), sale, null, null))
                .isInstanceOf(InvalidProductException.class);
    }

    private static ProductDraft saleDraft(Sale sale, VariantDraft... variants) {
        return new ProductDraft("Name", "Text", UUID.randomUUID(), List.of(COLOR), List.of(variants), sale, null, null);
    }

    private static VariantDraft reduced(String sku, String price, String salePrice, String... optionValues) {
        return new VariantDraft(sku, new BigDecimal(price), new BigDecimal(salePrice), List.of(optionValues));
    }

    private static void assertInvalid(List<OptionGroup> groups, VariantDraft... variants) {
        assertThatThrownBy(() -> draft("Name", groups, variants)).isInstanceOf(InvalidProductException.class);
    }

    private static ProductDraft draft(String name, List<OptionGroup> groups, VariantDraft... variants) {
        return new ProductDraft(name, "Description", UUID.randomUUID(), groups, List.of(variants), null, null, null);
    }

    private static VariantDraft variant(String sku, String price, String... optionValues) {
        return new VariantDraft(sku, new BigDecimal(price), null, List.of(optionValues));
    }
}
