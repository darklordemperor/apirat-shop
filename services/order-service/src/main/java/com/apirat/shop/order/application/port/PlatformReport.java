package com.apirat.shop.order.application.port;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

/** What all shops sold together. Orders count like in {@link SalesReport}. */
public interface PlatformReport {

    /** One entry for every day of the period, also for those without a sale. */
    List<SalesReport.Day> findDays(LocalDate from, LocalDate to, ZoneId zone);

    /** The highest sales first. */
    List<ShopSales> findBestShops(LocalDate from, LocalDate to, ZoneId zone, int limit);

    /** Returns that wait for the decision of an admin. */
    int countDisputedReturns();

    /** With the name the shop had in its latest order. */
    record ShopSales(UUID shopId, String name, int orders, BigDecimal sales) {}
}
