package com.apirat.shop.catalog.application.usecase;

import com.apirat.shop.catalog.application.port.ProductRepository;
import com.apirat.shop.catalog.application.port.ShopFollowerRepository;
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
    private static final Duration PAUSE = Duration.ofDays(1);

    private static final int MAX_RECIPIENTS_PER_EVENT = 500;

    private final ProductRepository products;
    private final ShopRepository shops;
    private final WishlistRepository wishlist;
    private final ShopFollowerRepository followers;
    private final EventOutbox outbox;

    public ProductNews(
            ProductRepository products,
            ShopRepository shops,
            WishlistRepository wishlist,
            ShopFollowerRepository followers,
            EventOutbox outbox) {
        this.products = products;
        this.shops = shops;
        this.wishlist = wishlist;
        this.followers = followers;
        this.outbox = outbox;
    }

    void tell(String recipientKeycloakSub, Kind kind, Product product, Shop shop, Instant now) {
        send(List.of(recipientKeycloakSub), kind, product, shop, null, now);
    }

    /** Tells the seller, unless nobody can buy the product anyway. */
    void tellSeller(UUID productId, Kind kind, Instant now) {
        products.findById(productId)
                .filter(product -> !product.hidden() && !product.blocked())
                .ifPresent(product -> {
                    Shop shop = shops.findById(product.shopId()).orElseThrow();
                    tell(shop.ownerKeycloakSub(), kind, product, shop, now);
                });
    }

    /** Tells everybody who has the product on their wishlist, unless they cannot buy it now. */
    void tellWishlists(UUID productId, Kind kind, Instant now) {
        Product product = products.findById(productId).orElse(null);
        if (product == null || product.hidden() || product.blocked()) {
            return;
        }
        Shop shop = shops.findById(product.shopId()).orElseThrow();
        List<String> customers = wishlist.findCustomers(productId);
        if (shop.sellerBlocked()
                || customers.isEmpty()
                || !wishlist.claimNews(productId, kind.name(), now, now.minus(PAUSE))) {
            return;
        }
        BigDecimal price = kind == Kind.PRICE_DROPPED ? product.lowestPriceAt(now) : null;
        sendToAll(customers, kind, product, shop, price, now);
    }

    /** Tells who follows the shop, but only of the first such product on a day. */
    void tellFollowers(Product product, Kind kind, Instant now) {
        if (product.hidden() || product.blocked()) {
            return;
        }
        Shop shop = shops.findById(product.shopId()).orElseThrow();
        if (shop.sellerBlocked()
                || shop.followers() == 0
                || !followers.claimNews(shop.id(), kind.name(), now, now.minus(PAUSE))) {
            return;
        }
        sendToAll(followers.findFollowers(shop.id()), kind, product, shop, product.lowestPriceAt(now), now);
    }

    /** Tells the followers when a sale with a limited number of units has just started. */
    void tellOfFlashSale(UUID productId, Instant now) {
        products.findById(productId)
                .filter(product -> product.onSaleAt(now) && product.sale().quantity() != null)
                .ifPresent(product -> tellFollowers(product, Kind.SALE_STARTED, now));
    }

    private void sendToAll(
            List<String> customers, Kind kind, Product product, Shop shop, BigDecimal price, Instant now) {
        for (int from = 0; from < customers.size(); from += MAX_RECIPIENTS_PER_EVENT) {
            int to = Math.min(customers.size(), from + MAX_RECIPIENTS_PER_EVENT);
            send(customers.subList(from, to), kind, product, shop, price, now);
        }
    }

    private void send(List<String> recipients, Kind kind, Product product, Shop shop, BigDecimal price, Instant now) {
        outbox.append(
                ProductNewsEvent.TOPIC,
                "product",
                product.id().toString(),
                now,
                new ProductNewsEvent(
                        recipients, kind, product.id(), product.slug(), product.name(), shop.name(), price, now));
    }
}
