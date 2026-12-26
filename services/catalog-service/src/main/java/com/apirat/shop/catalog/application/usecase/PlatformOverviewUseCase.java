package com.apirat.shop.catalog.application.usecase;

import com.apirat.shop.catalog.application.port.PlatformCounts;
import com.apirat.shop.catalog.application.port.PlatformCounts.Counts;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;

/** The numbers of this service on the first page of the admins. */
public class PlatformOverviewUseCase {

    /** Where a day ends for the shop, as in the sales of order-service. */
    private static final ZoneId ZONE = ZoneId.of("Asia/Bangkok");

    private static final int MAX_DAYS = 90;

    private final PlatformCounts counts;
    private final Clock clock;

    public PlatformOverviewUseCase(PlatformCounts counts, Clock clock) {
        this.counts = counts;
        this.clock = clock;
    }

    /** What is new came in the last {@code days} days, today included. */
    public Counts summarize(int days) {
        LocalDate from = LocalDate.now(clock.withZone(ZONE)).minusDays(Math.clamp(days, 1, MAX_DAYS) - 1L);
        return counts.count(from.atStartOfDay(ZONE).toInstant());
    }
}
