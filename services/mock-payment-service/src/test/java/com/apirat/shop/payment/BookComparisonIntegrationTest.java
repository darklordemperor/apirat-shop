package com.apirat.shop.payment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.apirat.shop.contracts.events.CheckoutStatusChangedEvent;
import com.apirat.shop.contracts.events.CheckoutStatusChangedEvent.Status;
import com.apirat.shop.contracts.events.OrderBooksEvent;
import com.apirat.shop.contracts.events.OrderCancelledEvent;
import com.apirat.shop.contracts.events.OrderCancelledEvent.RefundOutcome;
import com.apirat.shop.contracts.events.OrderCompletedEvent;
import com.apirat.shop.payment.application.usecase.CompareBooksUseCase;
import com.apirat.shop.payment.application.usecase.ManageWalletUseCase;
import com.apirat.shop.payment.application.usecase.ProcessPaymentUseCase;
import com.apirat.shop.payment.application.usecase.RefundOrderUseCase;
import com.apirat.shop.payment.domain.model.SimulatedOutcome;
import io.micrometer.core.instrument.MeterRegistry;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

@SpringBootTest(properties = "app.refund.retry-poll-interval-ms=3600000")
@AutoConfigureMockMvc
@Import(MockPaymentServiceTestConfiguration.class)
class BookComparisonIntegrationTest {

    private static final String BOOKS = "/api/v1/admin/books/mock-payment-service";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcClient jdbcClient;

    @Autowired
    private ProcessPaymentUseCase payments;

    @Autowired
    private RefundOrderUseCase refunds;

    @Autowired
    private ManageWalletUseCase wallets;

    @Autowired
    private CompareBooksUseCase compareBooks;

    @Autowired
    private MeterRegistry meterRegistry;

    private final UUID checkout = UUID.randomUUID();
    private final UUID order = UUID.randomUUID();

    @Test
    void recordsThatAgreeAreNoDifference() {
        assertThat(compare(false, null, false, null))
                .as("cancelled before there was a payment")
                .isEmpty();
        pay();
        assertThat(compare(true, null, false, null)).isEmpty();
        wallets.onOrderCompleted(
                UUID.randomUUID(),
                new OrderCompletedEvent(
                        order, "seller-" + order, new BigDecimal("95.00"), new BigDecimal("5.00"), Instant.now()));
        assertThat(compare(true, null, false, "100.00"))
                .as("with the commission")
                .isEmpty();
        assertThat(meterRegistry.get("apirat.books.last.check.age").gauge().value())
                .isLessThan(60);
    }

    @Test
    void missingAndWrongAmountsAreFoundUntilTheyAreCorrected() {
        assertThat(compare(true, null, false, "0.00")).containsExactly("PAYMENT 100.00 null");
        pay();
        assertThat(compare(true, null, false, null)).as("gone by itself").isEmpty();
        assertThat(compare(false, null, false, null))
                .as("cancelled, but the money is kept")
                .containsExactly("PAYMENT null 100.00");
        assertThat(compare(true, "40.00", true, "60.00")).containsExactly("REFUND 40.00 null", "SALE 60.00 null");

        refund("30.00", RefundOutcome.FAILURE);
        assertThat(compare(true, "40.00", false, null)).containsExactly("REFUND 40.00 30.00");
        assertThat(compare(true, "30.00", false, null))
                .as("both know that it is still owed")
                .isEmpty();
        assertThat(compare(true, "30.00", true, null)).containsExactly("REFUND_STATUS SUCCEEDED FAILED");
        assertThat(compare(true, null, false, null)).as("nobody asked for it").containsExactly("REFUND null 30.00");
    }

    @Test
    void whatChangedAfterTheStatementIsLeftForTheNextOne() {
        pay();
        refund("100.00", RefundOutcome.SUCCESS);
        compareBooks.onOrderBooks(
                UUID.randomUUID(), statement(Instant.now().minusSeconds(3600), false, null, false, null));
        assertThat(differences()).isEmpty();
    }

    @Test
    void anAdminSettlesADifferenceUntilItBecomesAnotherOne() throws Exception {
        double before = open();
        compare(true, null, false, null);
        assertThat(open()).isEqualTo(before + 1);
        mockMvc.perform(get(BOOKS).with(user("SELLER"))).andExpect(status().isForbidden());
        mockMvc.perform(get(BOOKS).with(user("ADMIN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.checkoutId == '%s')].expected".formatted(checkout))
                        .value("100.00"));

        UUID id = jdbcClient
                .sql("SELECT id FROM book_differences WHERE checkout_id = :id")
                .param("id", checkout)
                .query(UUID.class)
                .single();
        settle(id, "CUSTOMER", "Paid by hand").andExpect(status().isForbidden());
        settle(id, "ADMIN", " ").andExpect(status().isBadRequest());
        settle(id, "ADMIN", "Paid by hand").andExpect(status().isNoContent());
        settle(id, "ADMIN", "Paid by hand").andExpect(status().isNotFound());
        compare(true, null, false, null);
        assertThat(open()).as("the same difference the next night").isEqualTo(before);

        payments.onCheckoutStatusChanged(UUID.randomUUID(), changed(Status.PENDING_PAYMENT, "99.00"));
        payments.charge("customer", checkout, "key-00001", SimulatedOutcome.SUCCESS);
        compare(true, null, false, null);
        assertThat(open()).as("another amount").isEqualTo(before + 1);
    }

    private double open() {
        return meterRegistry.get("apirat.books.differences").gauge().value();
    }

    private ResultActions settle(UUID id, String role, String note) throws Exception {
        return mockMvc.perform(post(BOOKS + "/{id}/settle", id)
                .with(user(role))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"note\":\"%s\"}".formatted(note)));
    }

    private void pay() {
        payments.onCheckoutStatusChanged(UUID.randomUUID(), changed(Status.PENDING_PAYMENT, "100.00"));
        payments.charge("customer", checkout, "key-00001", SimulatedOutcome.SUCCESS);
    }

    private CheckoutStatusChangedEvent changed(Status status, String amount) {
        return new CheckoutStatusChangedEvent(
                checkout,
                "customer",
                status,
                new BigDecimal(amount),
                List.of(),
                Instant.now().plusSeconds(900),
                Instant.now());
    }

    private void refund(String amount, RefundOutcome outcome) {
        refunds.onOrderCancelled(
                UUID.randomUUID(),
                new OrderCancelledEvent(
                        order, checkout, new BigDecimal(amount), List.of(), outcome, false, Instant.now()));
    }

    private List<String> compare(boolean paid, String refund, boolean refunded, String sold) {
        compareBooks.onOrderBooks(
                UUID.randomUUID(), statement(Instant.now().plusSeconds(60), paid, refund, refunded, sold));
        return differences();
    }

    private OrderBooksEvent statement(Instant until, boolean paid, String refund, boolean refunded, String sold) {
        return new OrderBooksEvent(
                until,
                List.of(new OrderBooksEvent.Checkout(
                        checkout,
                        paid,
                        new BigDecimal("100.00"),
                        List.of(new OrderBooksEvent.Order(
                                order, refund != null, amount(refund), refunded, amount(sold), List.of())))));
    }

    private static BigDecimal amount(String text) {
        return text == null ? null : new BigDecimal(text);
    }

    private List<String> differences() {
        return jdbcClient.sql("""
                        SELECT concat_ws(' ', kind, coalesce(expected, 'null'), coalesce(found, 'null'))
                        FROM book_differences WHERE checkout_id = :id ORDER BY kind
                        """).param("id", checkout).query(String.class).list();
    }

    private static RequestPostProcessor user(String role) {
        return jwt().authorities(new SimpleGrantedAuthority("ROLE_" + role)).jwt(builder -> builder.subject("sub"));
    }
}
