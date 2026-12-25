package com.apirat.shop.catalog.presentation.csv;

import static org.assertj.core.api.Assertions.assertThat;

import com.apirat.shop.catalog.domain.model.Category;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ProductCsvTest {

    private static final Category WOMEN = new Category(UUID.randomUUID(), "women", "Women", null);
    private static final Category MEN = new Category(UUID.randomUUID(), "men", "Men", null);
    private static final Category HATS = new Category(UUID.randomUUID(), "hats", "Hats", null);

    @Test
    void aCategoryIsFoundByItsPathOrByANameThatOnlyItHas() {
        Category shirts = below(WOMEN, "Shirts");
        Category menShirts = below(MEN, "Shirts");
        Category dresses = below(WOMEN, "Dresses");
        Category menHats = below(MEN, "Hats");

        assertThat(ProductCsv.categoriesByText(List.of(WOMEN, shirts, dresses, MEN, menShirts, menHats, HATS)))
                .containsEntry("women", WOMEN.id())
                .containsEntry("women > shirts", shirts.id())
                .containsEntry("men > shirts", menShirts.id())
                .doesNotContainKey("shirts")
                .containsEntry("dresses", dresses.id())
                // The main category is called just that
                .containsEntry("hats", HATS.id())
                .containsEntry("men > hats", menHats.id());
        assertThat(ProductCsv.categoryPath(shirts, WOMEN)).isEqualTo("Women > Shirts");
        assertThat(ProductCsv.categoryPath(WOMEN, null)).isEqualTo("Women");
    }

    private static Category below(Category parent, String name) {
        return new Category(UUID.randomUUID(), parent.slug() + "-" + name, name, parent.id());
    }
}
