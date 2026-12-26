package com.apirat.shop.catalog.application.usecase;

import com.apirat.shop.catalog.application.port.ProductRepository;
import com.apirat.shop.catalog.application.port.ReviewRepository;
import com.apirat.shop.catalog.application.port.ReviewRepository.DueReminder;
import com.apirat.shop.catalog.application.port.ShopRepository;
import com.apirat.shop.catalog.domain.model.Product;
import com.apirat.shop.catalog.domain.model.Shop;
import com.apirat.shop.contracts.events.ProductNewsEvent.Kind;
import com.apirat.shop.support.port.TransactionRunner;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Asks a customer once for a review, some days after they said that the product arrived. */
public class RemindOfReviewsUseCase {

    /** Long enough to try the product out. */
    static final Duration AFTER = Duration.ofDays(3);

    private static final int BATCH_SIZE = 200;

    private final ReviewRepository reviews;
    private final ProductRepository products;
    private final ShopRepository shops;
    private final ProductNews news;
    private final TransactionRunner transactions;
    private final Clock clock;

    public RemindOfReviewsUseCase(
            ReviewRepository reviews,
            ProductRepository products,
            ShopRepository shops,
            ProductNews news,
            TransactionRunner transactions,
            Clock clock) {
        this.reviews = reviews;
        this.products = products;
        this.shops = shops;
        this.news = news;
        this.transactions = transactions;
        this.clock = clock;
    }

    /** Returns how many customers were asked. Somebody who bought several products hears about one of them. */
    public int remindDue() {
        return transactions.inTransaction(() -> {
            Instant now = Instant.now(clock);
            List<DueReminder> due = reviews.takeDueReminders(now, BATCH_SIZE);
            Set<String> asked = new HashSet<>();
            for (DueReminder reminder : due) {
                String customer = reminder.customerKeycloakSub();
                if (!asked.contains(customer) && remind(reminder, now)) {
                    asked.add(customer);
                }
            }
            return asked.size();
        });
    }

    private boolean remind(DueReminder reminder, Instant now) {
        Product product = products.findById(reminder.productId()).orElse(null);
        if (product == null || product.hidden() || product.blocked()) {
            return false;
        }
        Shop shop = shops.findById(product.shopId()).orElseThrow();
        if (shop.sellerBlocked() || shop.ownerKeycloakSub().equals(reminder.customerKeycloakSub())) {
            return false;
        }
        news.tell(reminder.customerKeycloakSub(), Kind.REVIEW_REMINDER, product, shop, now);
        return true;
    }
}
