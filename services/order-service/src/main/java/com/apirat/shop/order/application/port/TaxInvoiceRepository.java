package com.apirat.shop.order.application.port;

import com.apirat.shop.order.domain.model.TaxInvoice;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface TaxInvoiceRepository {

    Optional<TaxInvoice> findByOrder(UUID orderId);

    /** All of the seller's shop from the first to the last of these days, in the order of their numbers. */
    List<TaxInvoice> findBySeller(String sellerKeycloakSub, LocalDate from, LocalDate to, ZoneId zone, int limit);

    /**
     * Stores the invoice with the next number of its shop in this year. An order that already has one keeps it, and
     * that one is returned. Must run in a transaction.
     */
    TaxInvoice issue(TaxInvoice draft, int year);
}
