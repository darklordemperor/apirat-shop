package com.apirat.shop.order.application.usecase;

import com.apirat.shop.order.application.port.SalesReport;
import com.apirat.shop.order.application.port.SalesReport.Day;
import com.apirat.shop.order.application.port.SalesReport.OrderRow;
import com.apirat.shop.order.application.port.SalesReport.ProductSales;
import com.apirat.shop.order.domain.exception.BusinessConflictException;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;

public class SellerSalesUseCase {

    /** Sellers and customers are in Thailand, so a day ends at midnight there. */
    private static final ZoneId ZONE = ZoneId.of("Asia/Bangkok");
    private static final int MAX_DAYS = 90;
    private static final int BEST_SELLERS = 5;
    private static final int MAX_ORDERS = 10_000;

    private final SalesReport report;
    private final Clock clock;

    public SellerSalesUseCase(SalesReport report, Clock clock) {
        this.report = report;
        this.clock = clock;
    }

    /** The last {@code days} days, today included. */
    public Summary summarize(String sellerKeycloakSub, int days) {
        LocalDate today = LocalDate.now(clock.withZone(ZONE));
        LocalDate from = today.minusDays(Math.clamp(days, 1, MAX_DAYS) - 1L);
        return new Summary(
                report.findDays(sellerKeycloakSub, from, today, ZONE),
                report.findBestSellers(sellerKeycloakSub, from, today, ZONE, BEST_SELLERS));
    }

    /** All orders placed from the first to the last of these days, for a file. */
    public List<OrderRow> listOrders(String sellerKeycloakSub, LocalDate from, LocalDate to) {
        List<OrderRow> orders = report.findOrders(sellerKeycloakSub, from, to, ZONE, MAX_ORDERS + 1);
        if (orders.size() > MAX_ORDERS) {
            throw new BusinessConflictException("report-too-large", "Choose a shorter period");
        }
        return orders;
    }

    public record Summary(List<Day> days, List<ProductSales> bestSellers) {
    }
}
