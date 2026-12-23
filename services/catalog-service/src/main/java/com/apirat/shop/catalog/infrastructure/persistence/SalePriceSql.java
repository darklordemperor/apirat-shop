package com.apirat.shop.catalog.infrastructure.persistence;

/** Fixed SQL for prices. Needs the variant as "v" and its product as "p". */
final class SalePriceSql {

    /** What a customer pays now, the same as {@link com.apirat.shop.catalog.domain.model.Product#priceAt}. */
    static final String CURRENT_PRICE = """
            (CASE WHEN p.sale_starts_at <= now() AND now() < p.sale_ends_at
                  THEN COALESCE(v.sale_price, v.price) ELSE v.price END)""";

    private SalePriceSql() {
    }
}
