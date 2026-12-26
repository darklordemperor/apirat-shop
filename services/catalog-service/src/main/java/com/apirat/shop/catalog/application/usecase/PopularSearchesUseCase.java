package com.apirat.shop.catalog.application.usecase;

import com.apirat.shop.catalog.application.port.ProductSearch;
import com.apirat.shop.catalog.application.port.SearchTerms;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Locale;

/**
 * What many customers search for. Everybody sees it, so a term needs several customers and has to find something. What
 * finds nothing is for the admins.
 */
public class PopularSearchesUseCase {

    private static final ZoneId ZONE = ZoneId.of("Asia/Bangkok");
    private static final int DAYS = 7;
    /** Admins look at them less often. */
    private static final int DAYS_MISSED = 30;

    private static final int MIN_LENGTH = 2;
    private static final int MAX_LENGTH = 50;
    private static final int MIN_CUSTOMERS = 3;
    private static final int SHOWN = 6;

    private final SearchTerms terms;
    private final ProductSearch products;
    private final Clock clock;

    public PopularSearchesUseCase(SearchTerms terms, ProductSearch products, Clock clock) {
        this.terms = terms;
        this.products = products;
        this.clock = clock;
    }

    public void count(String customerKeycloakSub, String text) {
        String term = text.strip().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
        if (term.length() < MIN_LENGTH || term.length() > MAX_LENGTH) {
            return;
        }
        LocalDate today = LocalDate.now(clock.withZone(ZONE));
        if (!findsSomething(term)) {
            terms.deleteMissedBefore(today.minusDays(DAYS_MISSED - 1L));
            terms.countMissed(term, customerKeycloakSub, today);
            return;
        }
        terms.deleteBefore(today.minusDays(DAYS - 1L));
        terms.count(term, customerKeycloakSub, today);
    }

    public List<String> list() {
        return terms.findPopular(MIN_CUSTOMERS, SHOWN);
    }

    private boolean findsSomething(String term) {
        ProductSearch.Page found = products.search(new ProductSearch.Criteria(
                true, null, null, term, null, null, null, ProductSearch.Filters.NONE, null, 0, 1));
        // Not when it only finds what is spelled in a similar way
        return found.totalItems() > 0 && !found.approximate();
    }
}
