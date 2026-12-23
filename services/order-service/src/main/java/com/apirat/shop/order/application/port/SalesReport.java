package com.apirat.shop.order.application.port;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

/** What a shop sold. Orders count on the day they were placed, unless they were never paid or gave the money back. */
public interface SalesReport {

    /** One entry for every day of the period, also for those without a sale. */
    List<Day> findDays(String sellerKeycloakSub, LocalDate from, LocalDate to, ZoneId zone);

    /** Most units first. */
    List<ProductSales> findBestSellers(String sellerKeycloakSub, LocalDate from, LocalDate to, ZoneId zone, int limit);

    /** {@code sales} is the price of the products after the coupons of the shop, without shipping. */
    record Day(LocalDate date, int orders, BigDecimal sales) {
    }

    /** With the name the product had in its latest order. */
    record ProductSales(UUID productId, String slug, String name, int units) {
    }
}
