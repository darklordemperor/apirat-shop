package com.apirat.shop.catalog.infrastructure.persistence;

import com.apirat.shop.catalog.application.port.ProductSearch;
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

        String orderBy = switch (criteria.sort()) {
            case NEWEST -> "p.created_at DESC, p.id";
            case PRICE_ASC -> "prices.min_price ASC, p.id";
            case PRICE_DESC -> "prices.min_price DESC, p.id";
        };
        params.put("limit", criteria.size());
        params.put("offset", (long) criteria.page() * criteria.size());
        List<Summary> items = jdbcClient.sql("""
                        SELECT p.id, p.slug, p.name, p.shop_id, s.name AS shop_name, s.is_mall, p.blocked,
                               s.seller_blocked, p.created_at, prices.min_price, prices.max_price, prices.variant_count
                        """ + filter + " ORDER BY " + orderBy + " LIMIT :limit OFFSET :offset")
                .params(params)
                .query((rs, rowNum) -> new Summary(
                        rs.getObject("id", UUID.class),
                        rs.getString("slug"),
                        rs.getString("name"),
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
    private static String buildFilter(Criteria criteria, Map<String, Object> params) {
        StringBuilder sql = new StringBuilder("""
                 FROM products p
                 JOIN shops s ON s.id = p.shop_id
                 JOIN categories c ON c.id = p.category_id
                 CROSS JOIN LATERAL (
                     SELECT min(v.price) AS min_price, max(v.price) AS max_price, count(*) AS variant_count
                     FROM product_variants v
                     WHERE v.product_id = p.id AND v.active
                 ) prices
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
        if (criteria.text() != null) {
            sql.append(" AND (p.name ILIKE :text OR s.name ILIKE :text)");
            params.put("text", "%" + escapeLike(criteria.text()) + "%");
        }
        return sql.toString();
    }

    private static String escapeLike(String text) {
        return text.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }
}
