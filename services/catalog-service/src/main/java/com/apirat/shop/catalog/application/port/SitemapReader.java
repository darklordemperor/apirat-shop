package com.apirat.shop.catalog.application.port;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Everything a search engine may index: visible products and shops, recently changed first.
 */
public interface SitemapReader {

    Sitemap read(int maxProducts, int maxShops);

    record Sitemap(List<ProductEntry> products, List<ShopEntry> shops) {
    }

    record ProductEntry(String slug, Instant updatedAt) {
    }

    record ShopEntry(UUID id, Instant updatedAt) {
    }
}
