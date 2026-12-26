package com.apirat.shop.inventory;

import static org.assertj.core.api.Assertions.assertThat;

import com.apirat.shop.contracts.events.CheckoutStatusChangedEvent;
import com.apirat.shop.contracts.events.CheckoutStatusChangedEvent.Status;
import com.apirat.shop.contracts.events.OrderBooksEvent;
import com.apirat.shop.contracts.events.OrderCancelledEvent;
import com.apirat.shop.contracts.events.OrderCancelledEvent.RefundOutcome;
import com.apirat.shop.contracts.events.VariantCreatedEvent;
import com.apirat.shop.inventory.application.port.StockBooks;
import com.apirat.shop.inventory.application.usecase.CompareBooksUseCase;
import com.apirat.shop.inventory.application.usecase.ManageStockUseCase;
import com.apirat.shop.inventory.application.usecase.ReserveStockUseCase;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;

@SpringBootTest
@AutoConfigureMockMvc
@Import(InventoryServiceTestConfiguration.class)
class BookComparisonIntegrationTest {

    @Autowired
    private JdbcClient jdbcClient;

    @Autowired
    private ManageStockUseCase manageStock;

    @Autowired
    private ReserveStockUseCase reserveStock;

    @Autowired
    private CompareBooksUseCase compareBooks;

    @Autowired
    private StockBooks books;

    private final UUID variant = UUID.randomUUID();
    private final UUID checkout = UUID.randomUUID();
    private final UUID order = UUID.randomUUID();

    @BeforeEach
    void stock() {
        manageStock.onVariantCreated(
                UUID.randomUUID(),
                new VariantCreatedEvent(
                        variant, UUID.randomUUID(), UUID.randomUUID(), "seller", "SKU", 10, Instant.now()));
    }

    @Test
    void unitsThatWereTakenAndPutBackAsTheOrderSaysAreNoDifference() {
        change(Status.PENDING_STOCK);
        change(Status.PAID);
        assertThat(compare(true, false, 2)).isEmpty();
        assertThat(compare(true, true, 2)).as("not put back").containsExactly("STOCK_BACK 2 null");

        cancelOrder();
        assertThat(compare(true, true, 2)).as("gone by itself").isEmpty();
        assertThat(compare(true, false, 2)).as("put back without a reason").containsExactly("STOCK_BACK null 2");
        assertThat(compare(true, true, 3)).containsExactly("STOCK_BACK 3 2", "STOCK_TAKEN 3 2");
    }

    @Test
    void unitsThatWereNeverTakenOrAreStillHeldAreFound() {
        assertThat(compare(true, false, 2)).containsExactly("STOCK_TAKEN 2 null");
        assertThat(compare(false, false, 2))
                .as("cancelled, and nothing is known")
                .isEmpty();
        change(Status.PENDING_STOCK);
        assertThat(compare(false, false, 2)).as("cancelled, but still held").containsExactly("STOCK_TAKEN null 2");
        change(Status.CANCELLED);
        assertThat(compare(false, false, 2)).isEmpty();
    }

    @Test
    void whatChangedAfterTheStatementIsLeftForTheNextOne() {
        change(Status.PENDING_STOCK);
        change(Status.PAID);
        cancelOrder();
        compareBooks.onOrderBooks(UUID.randomUUID(), statement(Instant.now().minusSeconds(3600), true, false, 9));
        assertThat(differences()).isEmpty();
    }

    @Test
    void aStockThatDoesNotFitItsReservationsOrItsHistoryIsCounted() {
        int before = books.countMismatches();
        change(Status.PENDING_STOCK);
        assertThat(books.countMismatches()).isEqualTo(before);
        jdbcClient
                .sql("UPDATE stock_items SET reserved = 1 WHERE variant_id = :id")
                .param("id", variant)
                .update();
        assertThat(books.countMismatches()).isEqualTo(before + 1);
        jdbcClient
                .sql("UPDATE stock_items SET reserved = 2, on_hand = 9 WHERE variant_id = :id")
                .param("id", variant)
                .update();
        assertThat(books.countMismatches()).isEqualTo(before + 1);
        jdbcClient
                .sql("UPDATE stock_items SET on_hand = 10 WHERE variant_id = :id")
                .param("id", variant)
                .update();
        assertThat(books.countMismatches()).isEqualTo(before);
    }

    private void change(Status status) {
        reserveStock.onCheckoutStatusChanged(
                UUID.randomUUID(),
                new CheckoutStatusChangedEvent(
                        checkout,
                        "customer",
                        status,
                        BigDecimal.TEN,
                        List.of(new CheckoutStatusChangedEvent.Item(variant, 2, order)),
                        null,
                        Instant.now()));
    }

    private void cancelOrder() {
        reserveStock.onOrderCancelled(
                UUID.randomUUID(),
                new OrderCancelledEvent(
                        order,
                        checkout,
                        BigDecimal.TEN,
                        List.of(new OrderCancelledEvent.Item(variant, 2)),
                        RefundOutcome.SUCCESS,
                        false,
                        Instant.now()));
    }

    private List<String> compare(boolean paid, boolean cancelled, int units) {
        compareBooks.onOrderBooks(UUID.randomUUID(), statement(Instant.now().plusSeconds(60), paid, cancelled, units));
        return differences();
    }

    private OrderBooksEvent statement(Instant until, boolean paid, boolean cancelled, int units) {
        return new OrderBooksEvent(
                until,
                List.of(new OrderBooksEvent.Checkout(
                        checkout,
                        paid,
                        BigDecimal.TEN,
                        List.of(new OrderBooksEvent.Order(
                                order,
                                cancelled,
                                null,
                                false,
                                null,
                                List.of(new OrderBooksEvent.Item(variant, units)))))));
    }

    private List<String> differences() {
        return jdbcClient.sql("""
                        SELECT concat_ws(' ', kind, coalesce(expected, 'null'), coalesce(found, 'null'))
                        FROM book_differences WHERE checkout_id = :id ORDER BY kind
                        """).param("id", checkout).query(String.class).list();
    }
}
