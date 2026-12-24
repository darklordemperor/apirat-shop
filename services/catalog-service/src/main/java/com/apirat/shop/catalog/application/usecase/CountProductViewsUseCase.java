package com.apirat.shop.catalog.application.usecase;

import com.apirat.shop.catalog.application.port.ProductViewCounter;
import com.apirat.shop.catalog.application.port.ProductViewCounter.ViewedProduct;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

public class CountProductViewsUseCase {

    /** As in the sales report of order-service, which these numbers are compared with. */
    private static final ZoneId ZONE = ZoneId.of("Asia/Bangkok");
    private static final int MAX_DAYS = 90;
    private static final int MOST_VIEWED = 50;

    private final ProductViewCounter views;
    private final Clock clock;

    public CountProductViewsUseCase(ProductViewCounter views, Clock clock) {
        this.views = views;
        this.clock = clock;
    }

    public void count(UUID productId) {
        views.count(productId, LocalDate.now(clock.withZone(ZONE)));
    }

    /** The last {@code days} days, today included. */
    public Summary summarize(String sellerKeycloakSub, int days) {
        LocalDate from = LocalDate.now(clock.withZone(ZONE)).minusDays(Math.clamp(days, 1, MAX_DAYS) - 1L);
        return new Summary(
                views.countAll(sellerKeycloakSub, from), views.findMostViewed(sellerKeycloakSub, from, MOST_VIEWED));
    }

    /** {@code total} is of all products, also of those that are not in the list. */
    public record Summary(long total, List<ViewedProduct> products) {
    }
}
