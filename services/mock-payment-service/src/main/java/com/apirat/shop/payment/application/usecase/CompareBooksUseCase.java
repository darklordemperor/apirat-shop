package com.apirat.shop.payment.application.usecase;

import com.apirat.shop.contracts.events.OrderBooksEvent;
import com.apirat.shop.payment.application.port.PaymentBooks;
import com.apirat.shop.payment.application.port.PaymentBooks.Charged;
import com.apirat.shop.payment.application.port.PaymentBooks.PaidBack;
import com.apirat.shop.payment.application.port.PaymentBooks.Sold;
import com.apirat.shop.payment.domain.model.PaymentStatus;
import com.apirat.shop.payment.domain.model.RefundStatus;
import com.apirat.shop.support.port.BookDifferences;
import com.apirat.shop.support.port.BookDifferences.Difference;
import com.apirat.shop.support.port.ProcessedEvents;
import com.apirat.shop.support.port.TransactionRunner;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Compares payments, refunds and sales with what order-service knows. Records differences, and corrects nothing. */
public class CompareBooksUseCase {

    private static final Logger log = LoggerFactory.getLogger(CompareBooksUseCase.class);
    /** The customer paid, whatever was given back later. */
    private static final Set<PaymentStatus> COLLECTED =
            EnumSet.of(PaymentStatus.SUCCEEDED, PaymentStatus.PARTIALLY_REFUNDED, PaymentStatus.REFUNDED);
    /** Nobody has money of the customer. */
    private static final Set<PaymentStatus> NOTHING_KEPT =
            EnumSet.of(PaymentStatus.CANCELLED, PaymentStatus.FAILED, PaymentStatus.REFUNDED);

    private final PaymentBooks books;
    private final BookDifferences differences;
    private final ProcessedEvents processedEvents;
    private final TransactionRunner transactions;
    private final Clock clock;

    public CompareBooksUseCase(
            PaymentBooks books,
            BookDifferences differences,
            ProcessedEvents processedEvents,
            TransactionRunner transactions,
            Clock clock) {
        this.books = books;
        this.differences = differences;
        this.processedEvents = processedEvents;
        this.transactions = transactions;
        this.clock = clock;
    }

    public void onOrderBooks(UUID eventId, OrderBooksEvent event) {
        transactions.inTransaction(() -> {
            Instant now = Instant.now(clock);
            if (processedEvents.markProcessed(eventId, OrderBooksEvent.TOPIC, now)) {
                List<Difference> found = compare(event);
                found.forEach(difference -> log.error("The records differ from those of the order: {}", difference));
                differences.replace(
                        event.checkouts().stream()
                                .map(OrderBooksEvent.Checkout::checkoutId)
                                .toList(),
                        found,
                        now);
            }
            return null;
        });
    }

    private List<Difference> compare(OrderBooksEvent event) {
        List<UUID> checkoutIds = event.checkouts().stream()
                .map(OrderBooksEvent.Checkout::checkoutId)
                .toList();
        List<UUID> orderIds = event.checkouts().stream()
                .flatMap(checkout -> checkout.orders().stream())
                .map(OrderBooksEvent.Order::orderId)
                .toList();
        Map<UUID, Charged> payments = books.findPayments(checkoutIds);
        Map<UUID, PaidBack> refunds = books.findRefunds(orderIds);
        Map<UUID, Sold> sales = books.findSales(orderIds);

        List<Difference> found = new ArrayList<>();
        for (OrderBooksEvent.Checkout checkout : event.checkouts()) {
            comparePayment(checkout, payments.get(checkout.checkoutId()), event.until(), found);
            for (OrderBooksEvent.Order order : checkout.orders()) {
                compareRefund(checkout.checkoutId(), order, refunds.get(order.orderId()), event.until(), found);
                compareSale(checkout.checkoutId(), order, sales.get(order.orderId()), event.until(), found);
            }
        }
        return found;
    }

    private static void comparePayment(
            OrderBooksEvent.Checkout checkout, Charged payment, Instant until, List<Difference> found) {
        UUID id = checkout.checkoutId();
        if (payment != null && payment.changedAt().isAfter(until)) {
            return;
        }
        if (checkout.paid()) {
            BigDecimal collected = payment != null && COLLECTED.contains(payment.status()) ? payment.amount() : null;
            if (!same(checkout.amount(), collected)) {
                found.add(Difference.ofAmounts(id, "PAYMENT", id, checkout.amount(), collected));
            }
        } else if (payment != null && !NOTHING_KEPT.contains(payment.status())) {
            found.add(Difference.ofAmounts(id, "PAYMENT", id, null, payment.amount()));
        }
    }

    private static void compareRefund(
            UUID checkoutId, OrderBooksEvent.Order order, PaidBack refund, Instant until, List<Difference> found) {
        if (refund != null && refund.changedAt().isAfter(until)) {
            return;
        }
        BigDecimal amount = refund == null ? null : refund.amount();
        if (!same(order.refund(), amount)) {
            found.add(Difference.ofAmounts(checkoutId, "REFUND", order.orderId(), order.refund(), amount));
        } else if (refund != null && order.refunded() != (refund.status() == RefundStatus.SUCCEEDED)) {
            found.add(new Difference(
                    checkoutId,
                    "REFUND_STATUS",
                    order.orderId(),
                    order.refunded() ? RefundStatus.SUCCEEDED.name() : null,
                    refund.status().name()));
        }
    }

    private static void compareSale(
            UUID checkoutId, OrderBooksEvent.Order order, Sold sale, Instant until, List<Difference> found) {
        if (sale != null && sale.bookedAt().isAfter(until)) {
            return;
        }
        BigDecimal amount = sale == null ? null : sale.amount();
        if (!same(order.sold(), amount)) {
            found.add(Difference.ofAmounts(checkoutId, "SALE", order.orderId(), order.sold(), amount));
        }
    }

    /** Nothing is booked for an amount of zero, so that is the same as nothing. */
    private static boolean same(BigDecimal expected, BigDecimal found) {
        return zeroIfNull(expected).compareTo(zeroIfNull(found)) == 0;
    }

    private static BigDecimal zeroIfNull(BigDecimal amount) {
        return amount == null ? BigDecimal.ZERO : amount;
    }
}
