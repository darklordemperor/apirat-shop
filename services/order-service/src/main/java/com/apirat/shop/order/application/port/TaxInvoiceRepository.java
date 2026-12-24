package com.apirat.shop.order.application.port;

import com.apirat.shop.order.domain.model.TaxInvoice;
import java.util.Optional;
import java.util.UUID;

public interface TaxInvoiceRepository {

    Optional<TaxInvoice> findByOrder(UUID orderId);

    /**
     * Stores the invoice with the next number of its shop in this year. An order that already has one keeps it, and
     * that one is returned. Must run in a transaction.
     */
    TaxInvoice issue(TaxInvoice draft, int year);
}
