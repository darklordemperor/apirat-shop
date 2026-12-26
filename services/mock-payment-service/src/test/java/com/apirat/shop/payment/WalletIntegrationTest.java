package com.apirat.shop.payment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.apirat.shop.contracts.ContractSamples;
import com.apirat.shop.contracts.events.AccountDeletedEvent;
import com.apirat.shop.contracts.events.CheckoutStatusChangedEvent;
import com.apirat.shop.contracts.events.CheckoutStatusChangedEvent.Status;
import com.apirat.shop.contracts.events.EventEnvelope;
import com.apirat.shop.contracts.events.OrderCancelledEvent;
import com.apirat.shop.contracts.events.OrderCancelledEvent.RefundOutcome;
import com.apirat.shop.contracts.events.OrderCompletedEvent;
import com.apirat.shop.contracts.events.SubscriptionPurchaseChangedEvent;
import com.apirat.shop.contracts.http.HttpHeaderNames;
import com.apirat.shop.payment.application.usecase.ManageWalletUseCase;
import com.apirat.shop.payment.application.usecase.ProcessPaymentUseCase;
import com.apirat.shop.payment.application.usecase.RefundOrderUseCase;
import com.apirat.shop.payment.infrastructure.scheduling.WalletCheckJob;
import io.micrometer.core.instrument.MeterRegistry;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest(properties = "app.refund.retry-poll-interval-ms=3600000")
@AutoConfigureMockMvc
@Import(MockPaymentServiceTestConfiguration.class)
class WalletIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcClient jdbcClient;

    @Autowired
    private JsonMapper jsonMapper;

    @Autowired
    private ProcessPaymentUseCase processPayment;

    @Autowired
    private RefundOrderUseCase refundOrder;

    @Autowired
    private ManageWalletUseCase wallets;

    @Autowired
    private WalletCheckJob walletCheck;

    @Autowired
    private MeterRegistry meterRegistry;

    private final String customer = "customer-" + UUID.randomUUID();
    private final String seller = "seller-" + UUID.randomUUID();

    @Test
    void toppingUpAddsMoneyOncePerKeyAndOnlyWhenTheBankAgrees() throws Exception {
        expectBalance("0");
        for (int request = 0; request < 2; request++) {
            topUp("key-00001", "500.25", "SUCCESS").andExpect(status().isOk());
        }
        topUp("key-00001", "600", "SUCCESS").andExpect(status().isConflict());
        topUp("key-00002", "100", "FAILURE").andExpect(jsonPath("$.outcome").value("FAILURE"));
        topUp("key-00003", "100", "TIMEOUT").andExpect(jsonPath("$.outcome").value("TIMEOUT"));
        for (String amount : List.of("0", "-5", "0.5", "10.001", "50000.01")) {
            topUp("key-00004", amount, "SUCCESS").andExpect(status().isBadRequest());
        }
        expectBalance("500.25");
        assertThat(entries(customer)).containsExactly("TOP_UP 500.25 500.25");

        mockMvc.perform(get("/api/v1/wallet/entries").with(user("CUSTOMER", customer)))
                .andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].kind").value("TOP_UP"));
        mockMvc.perform(get("/api/v1/wallet/entries").with(user("CUSTOMER", "someone-else")))
                .andExpect(jsonPath("$.totalItems").value(0));
        mockMvc.perform(get("/api/v1/wallet").with(user("SELLER", customer))).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/seller/wallet").with(user("CUSTOMER", customer)))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/wallet")).andExpect(status().isUnauthorized());
    }

    @Test
    void tooLittleMoneyLeavesThePaymentOpenAndEnoughPaysItOnce() throws Exception {
        UUID checkout = openPayment("250.50");
        topUp("key-00001", "250.49", "SUCCESS");
        payFromWallet(checkout, "key-pay-1")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.type").value("https://apirat.local/errors/wallet-insufficient"));
        assertThat(paymentStatus(checkout)).isEqualTo("PENDING");
        assertThat(decisions(checkout)).isEmpty();

        topUp("key-00002", "10", "SUCCESS");
        for (int request = 0; request < 2; request++) {
            payFromWallet(checkout, "key-pay-1")
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("SUCCEEDED"))
                    .andExpect(jsonPath("$.fromWallet").value(true));
        }
        payFromWallet(checkout, "key-pay-2").andExpect(status().isConflict());
        charge(checkout, "key-pay-1").andExpect(status().isConflict());
        assertThat(decisions(checkout)).containsExactly("true");
        expectBalance("9.99");

        mockMvc.perform(post("/api/v1/payments/{id}/charge-wallet", openPayment("1.00"))
                        .with(user("CUSTOMER", "someone-else"))
                        .header(HttpHeaderNames.IDEMPOTENCY_KEY, "key-pay-3"))
                .andExpect(status().isNotFound());
    }

    @Test
    void aRenewalIsTakenFromTheWalletAtOnceOrNotAtAll() throws Exception {
        topUp("key-00001", "200", "SUCCESS");
        Instant later = Instant.now().plusSeconds(900);
        UUID paid = renewal(later);
        assertThat(paymentStatus(paid)).isEqualTo("SUCCEEDED");
        assertThat(decisions(paid)).containsExactly("true");
        expectBalance("71.00");

        UUID tooExpensive = renewal(later);
        assertThat(paymentStatus(tooExpensive)).isEqualTo("CANCELLED");
        assertThat(decisions(tooExpensive)).containsExactly("false");
        topUp("key-00002", "200", "SUCCESS");
        assertThat(decisions(renewal(Instant.now()))).as("arrived too late").containsExactly("false");
        expectBalance("271.00");

        // The customer switched it off at the same moment
        processPayment.onSubscriptionPurchaseChanged(
                UUID.randomUUID(),
                new SubscriptionPurchaseChangedEvent(
                        paid,
                        customer,
                        SubscriptionPurchaseChangedEvent.Status.CANCELLED,
                        new BigDecimal("129.00"),
                        later,
                        true,
                        Instant.now()));
        assertThat(paymentStatus(paid)).isEqualTo("REFUNDED");
        expectBalance("400.00");
    }

    private UUID renewal(Instant expiresAt) {
        UUID purchase = UUID.randomUUID();
        UUID event = UUID.randomUUID();
        for (int delivery = 0; delivery < 2; delivery++) {
            processPayment.onSubscriptionPurchaseChanged(
                    event,
                    new SubscriptionPurchaseChangedEvent(
                            purchase,
                            customer,
                            SubscriptionPurchaseChangedEvent.Status.OPENED,
                            new BigDecimal("129.00"),
                            expiresAt,
                            true,
                            Instant.now()));
        }
        return purchase;
    }

    @Test
    void paymentsAtTheSameTimeNeverSpendMoreThanThereIs() throws Exception {
        topUp("key-00001", "100", "SUCCESS");
        List<Callable<Integer>> payments = new ArrayList<>();
        for (int number = 0; number < 8; number++) {
            UUID checkout = openPayment("30.00");
            payments.add(() -> payFromWallet(checkout, "key-pay-1")
                    .andReturn()
                    .getResponse()
                    .getStatus());
        }
        List<Integer> answers = new ArrayList<>();
        try (var executor = Executors.newFixedThreadPool(payments.size())) {
            for (var answer : executor.invokeAll(payments)) {
                answers.add(answer.get());
            }
        }
        assertThat(answers).containsOnly(200, 409);
        assertThat(answers.stream().filter(answer -> answer == 200)).hasSize(3);
        expectBalance("10.00");
    }

    @Test
    void whatWasPaidByWalletGoesBackThere() throws Exception {
        topUp("key-00001", "500", "SUCCESS");
        UUID checkout = openPayment("250.00");
        payFromWallet(checkout, "key-pay-1").andExpect(status().isOk());
        UUID order = UUID.randomUUID();
        // The bank is not involved, so it cannot refuse either
        cancelOrder(checkout, order, "100.00", RefundOutcome.FAILURE, false);
        cancelOrder(checkout, order, "100.00", RefundOutcome.FAILURE, false);
        expectBalance("350.00");
        assertThat(paymentStatus(checkout)).isEqualTo("PARTIALLY_REFUNDED");

        UUID late = openPayment("50.00");
        payFromWallet(late, "key-pay-1").andExpect(status().isOk());
        checkoutChanged(late, Status.CANCELLED, "50.00");
        checkoutChanged(late, Status.CANCELLED, "50.00");
        expectBalance("350.00");
        assertThat(paymentStatus(late)).isEqualTo("REFUNDED");
    }

    @Test
    void theCustomerChoosesWhereAnotherPaymentIsRefunded() throws Exception {
        UUID checkout = openPayment("250.00");
        charge(checkout, "key-pay-1")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fromWallet").value(false));
        cancelOrder(checkout, UUID.randomUUID(), "100.00", RefundOutcome.SUCCESS, null);
        expectBalance("0");
        cancelOrder(checkout, UUID.randomUUID(), "150.00", RefundOutcome.SUCCESS, true);
        expectBalance("150.00");
        assertThat(paymentStatus(checkout)).isEqualTo("REFUNDED");
    }

    @Test
    void eventsFromBeforeThereWereWalletsCanStillBeRead() {
        String json = """
                {"eventId":"%s","eventType":"x","schemaVersion":1,"payload":{"orderId":"%s","checkoutId":"%s",
                 "refundAmount":10,"items":[],"simulatedRefundOutcome":"SUCCESS","cancelledAt":"2026-01-01T00:00:00Z"}}
                """.formatted(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID());
        EventEnvelope<OrderCancelledEvent> envelope = jsonMapper.readValue(json, new TypeReference<>() {});
        assertThat(envelope.payload().refundToWallet()).isNull();
    }

    @Test
    void sellersAreCreditedOncePerCompletedOrderAndCanWithdrawIt() throws Exception {
        UUID order = UUID.randomUUID();
        OrderCompletedEvent completed =
                new OrderCompletedEvent(order, seller, new BigDecimal("135.00"), new BigDecimal("5.00"), Instant.now());
        UUID event = UUID.randomUUID();
        wallets.onOrderCompleted(event, completed);
        wallets.onOrderCompleted(event, completed);
        assertThat(entries(seller)).containsExactly("SALE 135.00 135.00");
        mockMvc.perform(get("/api/v1/seller/wallet/entries").with(user("SELLER", seller)))
                .andExpect(jsonPath("$.items[0].referenceId").value(order.toString()))
                .andExpect(jsonPath("$.items[0].commission").value(5.0));
        LocalDate today = LocalDate.now(ZoneId.of("Asia/Bangkok"));
        for (LocalDate day : List.of(today, today.minusDays(1))) {
            mockMvc.perform(get("/api/v1/seller/wallet/report")
                            .with(user("SELLER", seller))
                            .param("from", day.toString())
                            .param("to", day.toString()))
                    .andExpect(jsonPath("$.length()").value(day.equals(today) ? 1 : 0));
        }

        withdraw("key-00001", "135.01", "SUCCESS").andExpect(status().isConflict());
        withdraw("key-00002", "100", "FAILURE").andExpect(status().isOk());
        for (int request = 0; request < 2; request++) {
            withdraw("key-00003", "100", "SUCCESS").andExpect(status().isOk());
        }
        assertThat(entries(seller)).containsExactly("SALE 135.00 135.00", "WITHDRAWAL -100.00 35.00");
        mockMvc.perform(get("/api/v1/seller/wallet").with(user("SELLER", seller)))
                .andExpect(jsonPath("$.balance").value(35.0));
    }

    @Test
    void entriesCannotBeChangedAndAWrongBalanceIsNoticed() throws Exception {
        topUp("key-00001", "20", "SUCCESS");
        for (String change : List.of("UPDATE wallet_entries SET amount = 1", "DELETE FROM wallet_entries")) {
            assertThatThrownBy(() -> jdbcClient.sql(change).update())
                    .isInstanceOf(DataAccessException.class)
                    .hasMessageContaining("append-only");
        }
        assertThat(mismatches()).isZero();
        addToBalance("5");
        assertThat(mismatches()).isEqualTo(1);
        addToBalance("-5");
        assertThat(mismatches()).isZero();
    }

    @Test
    void whatIsLeftIsGivenUpWithTheAccount() throws Exception {
        topUp("key-000001", "80.00", "SUCCESS");
        mockMvc.perform(get("/api/v1/my-data/mock-payment-service").with(user("CUSTOMER", customer)))
                .andExpect(jsonPath("$.wallet[0].amount").value(80.0))
                .andExpect(jsonPath("$.payments").isEmpty());
        UUID eventId = UUID.randomUUID();
        AccountDeletedEvent deleted = new AccountDeletedEvent(UUID.randomUUID(), customer, Instant.now());
        wallets.onAccountDeleted(eventId, deleted);
        wallets.onAccountDeleted(eventId, deleted);
        expectBalance("0");
        assertThat(entries(customer)).containsExactly("TOP_UP 80.00 80.00", "FORFEITED -80.00 0.00");
    }

    private double mismatches() {
        walletCheck.compareBalancesWithLedger();
        return meterRegistry.get("apirat.wallets.mismatched").gauge().value();
    }

    private void addToBalance(String amount) {
        jdbcClient
                .sql("UPDATE wallet_accounts SET balance = balance + :amount WHERE owner_keycloak_sub = :sub")
                .param("amount", new BigDecimal(amount))
                .param("sub", customer)
                .update();
    }

    private UUID openPayment(String amount) {
        UUID checkout = UUID.randomUUID();
        checkoutChanged(checkout, Status.PENDING_PAYMENT, amount);
        return checkout;
    }

    private void checkoutChanged(UUID checkout, Status status, String amount) {
        processPayment.onCheckoutStatusChanged(
                UUID.randomUUID(),
                new CheckoutStatusChangedEvent(
                        checkout,
                        customer,
                        status,
                        new BigDecimal(amount),
                        List.of(),
                        Instant.now().plusSeconds(900),
                        Instant.now()));
    }

    private void cancelOrder(UUID checkout, UUID order, String amount, RefundOutcome outcome, Boolean toWallet) {
        refundOrder.onOrderCancelled(
                UUID.randomUUID(),
                new OrderCancelledEvent(
                        order, checkout, new BigDecimal(amount), List.of(), outcome, toWallet, Instant.now()));
    }

    private ResultActions topUp(String key, String amount, String outcome) throws Exception {
        return transfer("/api/v1/wallet/top-ups", user("CUSTOMER", customer), key, amount, outcome);
    }

    private ResultActions withdraw(String key, String amount, String outcome) throws Exception {
        return transfer("/api/v1/seller/wallet/withdrawals", user("SELLER", seller), key, amount, outcome);
    }

    private ResultActions transfer(String path, RequestPostProcessor user, String key, String amount, String outcome)
            throws Exception {
        return mockMvc.perform(post(path)
                .with(user)
                .header(HttpHeaderNames.IDEMPOTENCY_KEY, key)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"amount\":%s,\"outcome\":\"%s\"}".formatted(amount, outcome)));
    }

    private ResultActions payFromWallet(UUID checkout, String key) throws Exception {
        return mockMvc.perform(post("/api/v1/payments/{id}/charge-wallet", checkout)
                .with(user("CUSTOMER", customer))
                .header(HttpHeaderNames.IDEMPOTENCY_KEY, key));
    }

    private ResultActions charge(UUID checkout, String key) throws Exception {
        return mockMvc.perform(post("/api/v1/payments/{id}/charge", checkout)
                .with(user("CUSTOMER", customer))
                .header(HttpHeaderNames.IDEMPOTENCY_KEY, key)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"outcome\":\"SUCCESS\"}"));
    }

    private void expectBalance(String expected) throws Exception {
        String body = mockMvc.perform(get("/api/v1/wallet").with(user("CUSTOMER", customer)))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        ContractSamples.assertAnswers("http/payment-wallet", body);
        assertThat(jsonMapper.readTree(body).path("balance").decimalValue()).isEqualByComparingTo(expected);
    }

    private List<String> entries(String owner) {
        return jdbcClient.sql("""
                        SELECT concat_ws(' ', e.kind, e.amount, e.balance_after)
                        FROM wallet_entries e JOIN wallet_accounts a ON a.id = e.account_id
                        WHERE a.owner_keycloak_sub = :sub ORDER BY e.id
                        """).param("sub", owner).query(String.class).list();
    }

    private String paymentStatus(UUID checkout) {
        return jdbcClient
                .sql("SELECT status FROM payments WHERE checkout_id = :id")
                .param("id", checkout)
                .query(String.class)
                .single();
    }

    private List<String> decisions(UUID checkout) {
        return jdbcClient
                .sql("SELECT payload -> 'payload' ->> 'succeeded' FROM outbox_events WHERE aggregate_id = :id")
                .param("id", checkout.toString())
                .query(String.class)
                .list();
    }

    private static RequestPostProcessor user(String role, String sub) {
        return jwt().authorities(new SimpleGrantedAuthority("ROLE_" + role)).jwt(builder -> builder.subject(sub));
    }
}
