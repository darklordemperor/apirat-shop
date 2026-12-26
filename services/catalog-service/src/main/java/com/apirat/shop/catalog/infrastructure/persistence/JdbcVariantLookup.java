package com.apirat.shop.catalog.infrastructure.persistence;

import static com.apirat.shop.catalog.infrastructure.persistence.SalePriceSql.CURRENT_PRICE;

import com.apirat.shop.catalog.application.port.VariantLookup;
import com.apirat.shop.catalog.domain.model.Holiday;
import com.apirat.shop.catalog.domain.model.Preorder;
import com.apirat.shop.support.persistence.JdbcTimestamps;
import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class JdbcVariantLookup implements VariantLookup {

    private final JdbcClient jdbcClient;
    private final ShippingOptionsJson optionsJson;

    public JdbcVariantLookup(JdbcClient jdbcClient, ShippingOptionsJson optionsJson) {
        this.jdbcClient = jdbcClient;
        this.optionsJson = optionsJson;
    }

    @Override
    public List<VariantSnapshot> findByIds(Collection<UUID> variantIds) {
        if (variantIds.isEmpty()) {
            return List.of();
        }
        // A retired variant can have more values than the product now has groups; those lose their name only
        return jdbcClient
                .sql("""
                        SELECT v.id, v.product_id, p.slug, p.name, COALESCE(o.image_url, p.image_url) AS image_url,
                               v.sku, v.price AS regular_price,
                        """ + CURRENT_PRICE + """
                                AS price, v.shop_id, s.name AS shop_name,
                               p.sale_starts_at, p.sale_quantity, p.sale_per_customer,
                               p.weight_grams, p.preorder_ships_on, s.shipping_options, s.free_shipping_from, s.owner_keycloak_sub, s.is_mall,
                               s.closed_from, s.opens_on,
                               (v.active AND p.deleted_at IS NULL AND NOT p.blocked AND NOT p.hidden
                                   AND NOT s.seller_blocked)
                                   AS sellable,
                               COALESCE((
                                   SELECT string_agg(COALESCE(g.name || ': ', '') || o.value, ', ' ORDER BY o.ord)
                                   FROM unnest(v.option_values) WITH ORDINALITY AS o (value, ord)
                                   LEFT JOIN (
                                       SELECT name, row_number() OVER (ORDER BY position) AS ord
                                       FROM product_option_groups
                                       WHERE product_id = v.product_id
                                   ) g ON g.ord = o.ord
                               ), '') AS option_label
                        FROM product_variants v
                        JOIN products p ON p.id = v.product_id
                        JOIN shops s ON s.id = v.shop_id
                        LEFT JOIN product_option_pictures o
                               ON o.product_id = p.id AND o.option_value = v.option_values[1]
                        WHERE v.id IN (:ids)
                        """)
                .param("ids", variantIds)
                .query(this::mapRow)
                .list();
    }

    private static SaleLimit mapLimit(ResultSet rs) throws SQLException {
        Integer quantity = rs.getObject("sale_quantity", Integer.class);
        Integer perCustomer = rs.getObject("sale_per_customer", Integer.class);
        return quantity == null && perCustomer == null
                ? null
                : new SaleLimit(JdbcTimestamps.instant(rs, "sale_starts_at"), quantity, perCustomer);
    }

    private VariantSnapshot mapRow(ResultSet rs, int rowNum) throws SQLException {
        BigDecimal price = rs.getBigDecimal("price");
        BigDecimal regularPrice = rs.getBigDecimal("regular_price");
        Holiday holiday = JdbcShopRepository.holiday(rs);
        return new VariantSnapshot(
                rs.getObject("id", UUID.class),
                rs.getObject("product_id", UUID.class),
                rs.getString("slug"),
                rs.getString("name"),
                rs.getString("option_label"),
                rs.getString("sku"),
                price,
                regularPrice.compareTo(price) > 0 ? regularPrice : null,
                rs.getObject("shop_id", UUID.class),
                rs.getString("shop_name"),
                rs.getInt("weight_grams"),
                optionsJson.read(rs.getString("shipping_options")),
                rs.getBigDecimal("free_shipping_from"),
                rs.getString("owner_keycloak_sub"),
                rs.getBoolean("sellable"),
                rs.getBoolean("is_mall"),
                rs.getString("image_url"),
                regularPrice.compareTo(price) > 0 ? mapLimit(rs) : null,
                holiday != null && holiday.isOn(LocalDate.now(Holiday.ZONE)) ? holiday.opensOn() : null,
                Preorder.ahead(rs.getObject("preorder_ships_on", LocalDate.class)));
    }
}
