package com.apirat.shop.catalog.application.usecase;

import com.apirat.shop.catalog.application.port.ProductRepository;
import com.apirat.shop.catalog.application.port.ShopRepository;
import com.apirat.shop.catalog.application.port.WishlistRepository;
import com.apirat.shop.catalog.domain.model.Product;
import com.apirat.shop.catalog.domain.model.Shop;
import com.apirat.shop.contracts.events.ProductNewsEvent;
import com.apirat.shop.contracts.events.ProductNewsEvent.Kind;
import com.apirat.shop.support.port.EventOutbox;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Tells people about a product, as part of the transaction that changes it. */
public class ProductNews {

    /** Stock and prices can go up and down all day; nobody wants to read that every time. */
    private static final Duration WISHLIST_PAUSE = Duration.ofDays(1);
    private static final int MAX_RECIPIENTS_PER_EVENT = 500;

    private final ProductRepository products;
    private final ShopRepository shops;
    private final WishlistRepository wishlist;
    private final EventOutbox outbox;

    public ProductNews(
            ProductRepository products, ShopRepository shops, WishlistRepository wishlist, EventOutbox outbox) {
        this.products = products;
        this.shops = shops;
        this.wishlist = wishlist;
        this.outbox = outbox;
    }

    void tell(String recipientKeycloakSub, Kind kind, Product product, Shop shop, Instant now) {
        send(List.of(recipientKeycloakSub), kind, product, shop, null, now);
    }

    /** Tells everybody who has the product on their wishlist, unless they cannot buy it now. */
    void tellWishlists(UUID productId, Kind kind, Instant now) {
        Product product = products.findById(productId).orElse(null);
        if (product == null || product.hidden() || product.blocked()) {
            return;
        }
        Shop shop = shops.findById(product.shopId()).orElseThrow();
        List<String> customers = wishlist.findCustomers(productId);
        if (shop.sellerBlocked() || customers.isEmpty()
                || !wishlist.claimNews(productId, kind.name(), now, now.minus(WISHLIST_PAUSE))) {
            return;
        }
        BigDecimal price = kind == Kind.PRICE_DROPPED ? product.lowestPriceAt(now) : null;
        for (int from = 0; from < customers.size(); from += MAX_RECIPIENTS_PER_EVENT) {
            int to = Math.min(customers.size(), from + MAX_RECIPIENTS_PER_EVENT);
            send(customers.subList(from, to), kind, product, shop, price, now);
        }
    }

    private void send(
            List<String> recipients, Kind kind, Product product, Shop shop, BigDecimal price, Instant now) {
        outbox.append(ProductNewsEvent.TOPIC, "product", product.id().toString(), now, new ProductNewsEvent(
                recipients, kind, product.id(), product.slug(), product.name(), shop.name(), price, now));
    }
}
