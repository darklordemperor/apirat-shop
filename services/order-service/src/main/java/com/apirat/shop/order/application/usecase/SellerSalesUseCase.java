package com.apirat.shop.order.application.usecase;

import com.apirat.shop.order.application.port.SalesReport;
import com.apirat.shop.order.application.port.SalesReport.Day;
import com.apirat.shop.order.application.port.SalesReport.OrderRow;
import com.apirat.shop.order.application.port.SalesReport.ProductInterest;
import com.apirat.shop.order.application.port.SalesReport.ProductSales;
import com.apirat.shop.order.domain.exception.BusinessConflictException;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

public class SellerSalesUseCase {

    /** Sellers and customers are in Thailand, so a day ends at midnight there. */
    static final ZoneId ZONE = ZoneId.of("Asia/Bangkok");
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
        LocalDate today = today();
        LocalDate from = firstOf(days, today);
        return new Summary(
                report.findDays(sellerKeycloakSub, from, today, ZONE),
                report.findBestSellers(sellerKeycloakSub, from, today, ZONE, BEST_SELLERS));
    }

    /** What became of the attention for these products, and for all of the shop. For the same days. */
    public Interest findInterest(String sellerKeycloakSub, Collection<UUID> productIds, int days) {
        LocalDate today = today();
        LocalDate from = firstOf(days, today);
        return new Interest(
                report.findTotalInterest(sellerKeycloakSub, from, today, ZONE),
                report.findInterest(sellerKeycloakSub, productIds, from, today, ZONE));
    }

    /** Additions to carts are only counted for reports, and no report is about an earlier day. */
    public int forgetOldAdditions() {
        return report.forgetAdditionsBefore(firstOf(MAX_DAYS, today()));
    }

    private LocalDate today() {
        return LocalDate.now(clock.withZone(ZONE));
    }

    private static LocalDate firstOf(int days, LocalDate today) {
        return today.minusDays(Math.clamp(days, 1, MAX_DAYS) - 1L);
    }

    /** All orders placed from the first to the last of these days, for a file. */
    public List<OrderRow> listOrders(String sellerKeycloakSub, LocalDate from, LocalDate to) {
        List<OrderRow> orders = report.findOrders(sellerKeycloakSub, from, to, ZONE, MAX_ORDERS + 1);
        if (orders.size() > MAX_ORDERS) {
            throw new BusinessConflictException("report-too-large", "Choose a shorter period");
        }
        return orders;
    }

    public record Interest(ProductInterest total, List<ProductInterest> products) {
    }

    public record Summary(List<Day> days, List<ProductSales> bestSellers) {
    }
}
