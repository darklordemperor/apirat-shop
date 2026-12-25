package com.apirat.shop.inventory.application.usecase;

import com.apirat.shop.contracts.events.OrderBooksEvent;
import com.apirat.shop.inventory.application.port.StockBooks;
import com.apirat.shop.inventory.application.port.StockBooks.Reserved;
import com.apirat.shop.inventory.domain.model.ReservationStatus;
import com.apirat.shop.support.port.BookDifferences;
import com.apirat.shop.support.port.BookDifferences.Difference;
import com.apirat.shop.support.port.ProcessedEvents;
import com.apirat.shop.support.port.TransactionRunner;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Compares the units taken out and put back with what order-service knows. Records differences, and corrects nothing. */
public class CompareBooksUseCase {

    private static final Logger log = LoggerFactory.getLogger(CompareBooksUseCase.class);

    private final StockBooks books;
    private final BookDifferences differences;
    private final ProcessedEvents processedEvents;
    private final TransactionRunner transactions;
    private final Clock clock;

    public CompareBooksUseCase(
            StockBooks books,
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
        Map<UUID, Reserved> reservations = books.findReservations(event.checkouts().stream()
                .map(OrderBooksEvent.Checkout::checkoutId)
                .toList());
        Map<UUID, Map<UUID, Integer>> unitsBack = books.findUnitsBack(
                event.checkouts().stream()
                        .flatMap(checkout -> checkout.orders().stream())
                        .map(OrderBooksEvent.Order::orderId)
                        .toList(),
                event.until());

        List<Difference> found = new ArrayList<>();
        for (OrderBooksEvent.Checkout checkout : event.checkouts()) {
            Reserved reservation = reservations.get(checkout.checkoutId());
            if (reservation != null && reservation.changedAt().isAfter(event.until())) {
                continue;
            }
            compareTaken(checkout, reservation, found);
            for (OrderBooksEvent.Order order : checkout.orders()) {
                Map<UUID, Integer> back = unitsBack.get(order.orderId());
                Map<UUID, Integer> expected = order.cancelled() ? units(List.of(order)) : Map.of();
                if (back != null) {
                    compareUnits(checkout.checkoutId(), "STOCK_BACK", expected, back, found);
                }
            }
        }
        return found;
    }

    private static void compareTaken(OrderBooksEvent.Checkout checkout, Reserved reservation, List<Difference> found) {
        boolean taken = reservation != null && reservation.status() == ReservationStatus.COMMITTED;
        boolean held = reservation != null && reservation.status() == ReservationStatus.RESERVED;
        // Units that are still held for a finished checkout are as wrong as units that were not taken
        Map<UUID, Integer> expected = checkout.paid() ? units(checkout.orders()) : Map.of();
        Map<UUID, Integer> gone = taken || (held && !checkout.paid()) ? reservation.units() : Map.of();
        compareUnits(checkout.checkoutId(), "STOCK_TAKEN", expected, gone, found);
    }

    private static void compareUnits(
            UUID checkoutId,
            String kind,
            Map<UUID, Integer> expected,
            Map<UUID, Integer> actual,
            List<Difference> found) {
        expected.forEach((variantId, units) -> {
            if (!units.equals(actual.get(variantId))) {
                found.add(new Difference(checkoutId, kind, variantId, units.toString(), text(actual.get(variantId))));
            }
        });
        actual.forEach((variantId, units) -> {
            if (!expected.containsKey(variantId)) {
                found.add(new Difference(checkoutId, kind, variantId, null, units.toString()));
            }
        });
    }

    private static String text(Integer units) {
        return units == null ? null : units.toString();
    }

    private static Map<UUID, Integer> units(List<OrderBooksEvent.Order> orders) {
        return orders.stream()
                .flatMap(order -> order.items().stream())
                .collect(Collectors.toMap(
                        OrderBooksEvent.Item::variantId, OrderBooksEvent.Item::quantity, Integer::sum));
    }
}
