package com.apirat.shop.order.application.usecase;

import com.apirat.shop.order.application.port.TaxInvoiceRepository;
import com.apirat.shop.order.domain.model.Order;
import com.apirat.shop.order.domain.model.TaxInvoice;
import com.apirat.shop.order.domain.model.TaxInvoice.Buyer;
import com.apirat.shop.support.port.TransactionRunner;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.Optional;
import java.util.UUID;

/** A customer asks for the tax invoice of an order that is completed. */
public class IssueTaxInvoiceUseCase {

    private static final ZoneId THAILAND = ZoneId.of("Asia/Bangkok");

    private final OrderLifecycleUseCase orders;
    private final TaxInvoiceRepository invoices;
    private final TransactionRunner transactions;
    private final Clock clock;

    public IssueTaxInvoiceUseCase(
            OrderLifecycleUseCase orders, TaxInvoiceRepository invoices, TransactionRunner transactions, Clock clock) {
        this.orders = orders;
        this.invoices = invoices;
        this.transactions = transactions;
        this.clock = clock;
    }

    public Optional<TaxInvoice> find(String customerKeycloakSub, UUID orderId) {
        return invoices.findByOrder(orders.getForCustomer(customerKeycloakSub, orderId).id());
    }

    /** An order has one invoice. Asking again returns it as it is, also with other details. */
    public TaxInvoice issue(String customerKeycloakSub, UUID orderId, Buyer buyer) {
        Order order = orders.getForCustomer(customerKeycloakSub, orderId);
        Instant now = Instant.now(clock);
        TaxInvoice draft = TaxInvoice.draft(order, buyer, now);
        return transactions.inTransaction(() -> invoices.issue(draft, now.atZone(THAILAND).getYear()));
    }
}
