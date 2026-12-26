package com.apirat.shop.catalog.infrastructure.persistence;

import com.apirat.shop.catalog.application.port.SitemapReader;
import com.apirat.shop.support.persistence.JdbcTimestamps;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class JdbcSitemapReader implements SitemapReader {

    private final JdbcClient jdbcClient;

    public JdbcSitemapReader(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    @Override
    public Sitemap read(int maxProducts, int maxShops) {
        List<ProductEntry> products = jdbcClient
                .sql("""
                        SELECT p.slug, p.updated_at
                        FROM products p
                        JOIN shops s ON s.id = p.shop_id
                        WHERE p.deleted_at IS NULL AND NOT p.blocked AND NOT p.hidden AND NOT s.seller_blocked
                        ORDER BY p.updated_at DESC, p.id
                        LIMIT :limit
                        """)
                .param("limit", maxProducts)
                .query((rs, rowNum) -> new ProductEntry(rs.getString("slug"), JdbcTimestamps.instant(rs, "updated_at")))
                .list();
        List<ShopEntry> shops = jdbcClient
                .sql("""
                        SELECT id, updated_at FROM shops WHERE NOT seller_blocked
                        ORDER BY updated_at DESC, id
                        LIMIT :limit
                        """)
                .param("limit", maxShops)
                .query((rs, rowNum) ->
                        new ShopEntry(rs.getObject("id", UUID.class), JdbcTimestamps.instant(rs, "updated_at")))
                .list();
        return new Sitemap(products, shops);
    }
}
