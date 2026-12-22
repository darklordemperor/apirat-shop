package com.apirat.shop.catalog.infrastructure.persistence;

import com.apirat.shop.catalog.application.port.ProductSearch;
import com.apirat.shop.support.persistence.JdbcTimestamps;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class JdbcProductSearch implements ProductSearch {

    private final JdbcClient jdbcClient;

    public JdbcProductSearch(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    @Override
    public Page search(Criteria criteria) {
        Map<String, Object> params = new HashMap<>();
        String filter = buildFilter(criteria, params);

        long total = jdbcClient.sql("SELECT count(*) " + filter).params(params).query(Long.class).single();
        if (total == 0) {
            return Page.empty(criteria);
        }

        String orderBy = (criteria.publicOnly() ? "p.in_stock DESC, " : "") + switch (criteria.sort()) {
            case NEWEST -> "p.created_at DESC, p.id";
            case PRICE_ASC -> "p.min_price ASC, p.id";
            case PRICE_DESC -> "p.min_price DESC, p.id";
        };
        params.put("limit", criteria.size());
        params.put("offset", (long) criteria.page() * criteria.size());
        // The page is cut first, so variants are read only for the products on it
        List<Summary> items = jdbcClient.sql("""
                        SELECT p.*, variants.max_price, variants.variant_count
                        FROM (
                            SELECT p.id, p.slug, p.name, p.image_url, p.shop_id, s.name AS shop_name, s.is_mall,
                                   p.blocked, s.seller_blocked, p.created_at, p.min_price, p.in_stock
                        """ + filter + " ORDER BY " + orderBy + """
                             LIMIT :limit OFFSET :offset
                        ) p
                        CROSS JOIN LATERAL (
                            SELECT max(v.price) AS max_price, count(*) AS variant_count
                            FROM product_variants v
                            WHERE v.product_id = p.id AND v.active
                        ) variants
                        ORDER BY\s""" + orderBy)
                .params(params)
                .query((rs, rowNum) -> new Summary(
                        rs.getObject("id", UUID.class),
                        rs.getString("slug"),
                        rs.getString("name"),
                        rs.getString("image_url"),
                        rs.getObject("shop_id", UUID.class),
                        rs.getString("shop_name"),
                        rs.getBoolean("is_mall"),
                        rs.getBigDecimal("min_price"),
                        rs.getBigDecimal("max_price"),
                        rs.getInt("variant_count"),
                        rs.getBoolean("blocked"),
                        rs.getBoolean("seller_blocked"),
                        JdbcTimestamps.instant(rs, "created_at")))
                .list();
        return new Page(items, criteria.page(), criteria.size(), total);
    }

    /** Only fixed SQL fragments are concatenated; every user value is a bound parameter. */
    private String buildFilter(Criteria criteria, Map<String, Object> params) {
        StringBuilder sql = new StringBuilder("""
                 FROM products p
                 JOIN shops s ON s.id = p.shop_id
                 JOIN categories c ON c.id = p.category_id
                 WHERE p.deleted_at IS NULL
                """);
        if (criteria.publicOnly()) {
            sql.append(" AND NOT p.blocked AND NOT s.seller_blocked");
        }
        if (criteria.blocked() != null) {
            sql.append(" AND p.blocked = :blocked");
            params.put("blocked", criteria.blocked());
        }
        if (criteria.shopId() != null) {
            sql.append(" AND p.shop_id = :shopId");
            params.put("shopId", criteria.shopId());
        }
        if (criteria.categorySlug() != null) {
            sql.append(" AND c.slug = :categorySlug");
            params.put("categorySlug", criteria.categorySlug());
        }
        if (criteria.mallOnly()) {
            sql.append(" AND s.is_mall");
        }
        addPriceFilter(criteria.price(), sql, params);
        if (criteria.text() != null) {
            String pattern = "%" + escapeLike(criteria.text()) + "%";
            sql.append(" AND (p.name ILIKE :text OR p.shop_id = ANY (CAST(:namedShops AS UUID[])))");
            params.put("text", pattern);
            params.put("namedShops", findShopsNamed(pattern));
        }
        return sql.toString();
    }

    private static void addPriceFilter(PriceRange price, StringBuilder sql, Map<String, Object> params) {
        if (price.max() != null) {
            // Enough on its own without a lower end, and it can use the index
            sql.append(" AND p.min_price <= :maxPrice");
            params.put("maxPrice", price.max());
        }
        if (price.min() != null) {
            sql.append("""
                     AND EXISTS (SELECT 1 FROM product_variants v
                                 WHERE v.product_id = p.id AND v.active AND v.price >= :minPrice
                    """);
            sql.append(price.max() == null ? ")" : " AND v.price <= :maxPrice)");
            params.put("minPrice", price.min());
        }
    }

    /**
     * Looked up before the products: PostgreSQL uses the index on the product name only when it knows how few
     * shops match.
     */
    private String[] findShopsNamed(String pattern) {
        return jdbcClient.sql("SELECT id FROM shops WHERE name ILIKE :pattern")
                .param("pattern", pattern)
                .query((rs, rowNum) -> rs.getString("id"))
                .list()
                .toArray(String[]::new);
    }

    private static String escapeLike(String text) {
        return text.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }
}
