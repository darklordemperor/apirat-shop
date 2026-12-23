package com.apirat.shop.catalog.infrastructure.persistence;

/** Fixed SQL for prices. Needs the variant as "v" and its product as "p". */
final class SalePriceSql {

    /** The same as {@link com.apirat.shop.catalog.domain.model.Sale#runsAt}. Needs only the product. */
    static final String SALE_RUNS = """
            (p.sale_starts_at <= now() AND now() < p.sale_ends_at
                  AND (p.sale_quantity IS NULL OR p.sale_claimed < p.sale_quantity))""";

    /** What a customer pays now, the same as {@link com.apirat.shop.catalog.domain.model.Product#priceAt}. */
    static final String CURRENT_PRICE =
            "(CASE WHEN " + SALE_RUNS + " THEN COALESCE(v.sale_price, v.price) ELSE v.price END)";

    private SalePriceSql() {
    }
}
