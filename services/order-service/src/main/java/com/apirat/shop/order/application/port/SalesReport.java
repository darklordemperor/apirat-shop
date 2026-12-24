package com.apirat.shop.order.application.port;

import com.apirat.shop.order.domain.model.OrderStatus;
import com.apirat.shop.order.domain.model.RefundStatus;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

/** What a shop sold. Orders count on the day they were placed, unless they were never paid or gave the money back. */
public interface SalesReport {

    /** One entry for every day of the period, also for those without a sale. */
    List<Day> findDays(String sellerKeycloakSub, LocalDate from, LocalDate to, ZoneId zone);

    /** Most units first. */
    List<ProductSales> findBestSellers(String sellerKeycloakSub, LocalDate from, LocalDate to, ZoneId zone, int limit);

    /** Every order that was placed in the period, whatever became of it. Oldest first. */
    List<OrderRow> findOrders(String sellerKeycloakSub, LocalDate from, LocalDate to, ZoneId zone, int limit);

    /** How often the products came into a cart and were bought. Products without either are left out. */
    List<ProductInterest> findInterest(
            String sellerKeycloakSub, Collection<UUID> productIds, LocalDate from, LocalDate to, ZoneId zone);

    /** The same for all products of the seller together; its product is null. */
    ProductInterest findTotalInterest(String sellerKeycloakSub, LocalDate from, LocalDate to, ZoneId zone);

    /** Returns how many entries about additions to carts it deleted. */
    int forgetAdditionsBefore(LocalDate day);

    /** {@code bought} is the number of orders with the product, not of units. */
    record ProductInterest(UUID productId, long carted, long bought) {
    }

    /**
     * {@code products} names all of them with their options and quantities. {@code discountByShop} says who paid for the
     * discounts: the shop or the platform, which always pays the {@code pointsDiscount}. {@code refund} is null when no money went back.
     */
    record OrderRow(
            UUID id,
            Instant createdAt,
            OrderStatus status,
            String products,
            int units,
            BigDecimal subtotal,
            BigDecimal productDiscount,
            BigDecimal shippingFee,
            BigDecimal shippingDiscount,
            boolean discountByShop,
            BigDecimal pointsDiscount,
            BigDecimal total,
            BigDecimal refund,
            RefundStatus refundStatus
    ) {
    }

    /** {@code sales} is the price of the products after the coupons of the shop, without shipping. */
    record Day(LocalDate date, int orders, BigDecimal sales) {
    }

    /** With the name the product had in its latest order. */
    record ProductSales(UUID productId, String slug, String name, int units) {
    }
}
