package com.apirat.shop.order.domain.model;

import java.time.Instant;

/**
 * Of a sale that is limited: how many units there are, and how many one customer gets. Null means no such limit.
 */
public record SaleLimit(Instant startsAt, Integer quantity, Integer perCustomer) {
}
