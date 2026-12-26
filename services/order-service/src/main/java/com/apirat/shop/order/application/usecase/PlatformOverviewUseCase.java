package com.apirat.shop.order.application.usecase;

import com.apirat.shop.order.application.port.PlatformReport;
import com.apirat.shop.order.application.port.PlatformReport.ShopSales;
import com.apirat.shop.order.application.port.SalesReport.Day;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;

/** The numbers of this service on the first page of the admins. */
public class PlatformOverviewUseCase {

    private static final int MAX_DAYS = 90;
    private static final int BEST_SHOPS = 5;

    private final PlatformReport report;
    private final Clock clock;

    public PlatformOverviewUseCase(PlatformReport report, Clock clock) {
        this.report = report;
        this.clock = clock;
    }

    /** The last {@code days} days, today included. */
    public Overview summarize(int days) {
        LocalDate today = LocalDate.now(clock.withZone(SellerSalesUseCase.ZONE));
        LocalDate from = today.minusDays(Math.clamp(days, 1, MAX_DAYS) - 1L);
        return new Overview(
                report.findDays(from, today, SellerSalesUseCase.ZONE),
                report.findBestShops(from, today, SellerSalesUseCase.ZONE, BEST_SHOPS),
                report.countDisputedReturns());
    }

    public record Overview(List<Day> days, List<ShopSales> bestShops, int disputedReturns) {}
}
