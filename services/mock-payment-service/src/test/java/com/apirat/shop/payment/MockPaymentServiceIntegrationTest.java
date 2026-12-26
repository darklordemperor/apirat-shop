package com.apirat.shop.payment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.apirat.shop.contracts.events.CashCollectedEvent;
import com.apirat.shop.contracts.events.CheckoutStatusChangedEvent;
import com.apirat.shop.contracts.events.CheckoutStatusChangedEvent.Status;
import com.apirat.shop.contracts.events.EventEnvelope;
import com.apirat.shop.contracts.events.OrderCancelledEvent;
import com.apirat.shop.contracts.events.OrderCancelledEvent.RefundOutcome;
import com.apirat.shop.contracts.events.OrderReturnedEvent;
import com.apirat.shop.contracts.events.SubscriptionPurchaseChangedEvent;
import com.apirat.shop.contracts.http.HttpHeaderNames;
import com.apirat.shop.payment.application.usecase.RefundOrderUseCase;
import com.apirat.shop.payment.domain.model.SimulatedOutcome;
import io.micrometer.core.instrument.MeterRegistry;
import java.math.BigDecimal;
import java.time.Duration;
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
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest(properties = "app.refund.retry-poll-interval-ms=3600000")
@AutoConfigureMockMvc
@Import(MockPaymentServiceTestConfiguration.class)
class MockPaymentServiceIntegrationTest {

    private static final Duration TIMEOUT = Duration.ofSeconds(30);
    private static final String CUSTOMER = "customer-sub";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcClient jdbcClient;

    @Autowired
    private KafkaTemplate<String, String> kafkaTemplate;

    @Autowired
    private JsonMapper jsonMapper;

    @Autowired
    private RefundOrderUseCase refundOrder;

    @Autowired
    private MeterRegistry meterRegistry;

    @Test
    void paymentModesRequiresAuthenticatedCustomerAndEchoesRequestId() throws Exception {
        mockMvc.perform(get("/api/v1/payments/modes"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().exists(HttpHeaderNames.X_REQUEST_ID));
        mockMvc.perform(get("/api/v1/payments/modes").with(asCustomer(CUSTOMER)))
                .andExpect(status().isOk())
                .andExpect(header().exists(HttpHeaderNames.X_REQUEST_ID))
                .andExpect(jsonPath("$.supportedOutcomes[0]").value("SUCCESS"));
    }

    @Test
    void chargesOnceForARepeatedIdempotencyKey() throws Exception {
        UUID checkout = openPayment(Instant.now().plusSeconds(900));
        mockMvc.perform(get("/api/v1/payments/{id}", checkout).with(asCustomer("someone-else")))
                .andExpect(status().isNotFound());
        mockMvc.perform(post("/api/v1/payments/{id}/charge", checkout)
                        .with(asCustomer(CUSTOMER))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"outcome\":\"SUCCESS\"}"))
                .andExpect(status().isBadRequest());

        for (int request = 0; request < 2; request++) {
            charge(checkout, "key-00001", "SUCCESS")
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.amount").value(250.5))
                    .andExpect(jsonPath("$.status").value("SUCCEEDED"));
        }
        assertThat(decisions(checkout)).containsExactly("true");
        charge(checkout, "key-00001", "FAILURE").andExpect(status().isConflict());
        charge(checkout, "key-00002", "SUCCESS").andExpect(status().isConflict());
    }

    @Test
    void timeoutDecidesNothingAndCanBeRetriedButFailureIsFinal() throws Exception {
        UUID checkout = openPayment(Instant.now().plusSeconds(900));
        charge(checkout, "key-00001", "TIMEOUT").andExpect(jsonPath("$.status").value("PROCESSING"));
        assertThat(decisions(checkout)).isEmpty();
        charge(checkout, "key-00002", "FAILURE").andExpect(jsonPath("$.status").value("FAILED"));
        assertThat(decisions(checkout)).containsExactly("false");
        charge(checkout, "key-00003", "SUCCESS").andExpect(status().isConflict());
    }

    @Test
    void expiredPaymentCannotBeCharged() throws Exception {
        UUID checkout = openPayment(Instant.now().minusSeconds(1));
        charge(checkout, "key-00001", "SUCCESS").andExpect(status().isConflict());
        assertThat(decisions(checkout)).isEmpty();
    }

    @Test
    void cancelledCheckoutRefundsACompletedChargeAndClosesAnOpenOne() throws Exception {
        UUID charged = openPayment(Instant.now().plusSeconds(900));
        UUID open = openPayment(Instant.now().plusSeconds(900));
        charge(charged, "key-00001", "SUCCESS").andExpect(status().isOk());

        publish(charged, Status.CANCELLED, null);
        publish(open, Status.CANCELLED, null);
        awaitStatus(charged, "REFUNDED");
        awaitStatus(open, "CANCELLED");
        charge(open, "key-00001", "SUCCESS").andExpect(status().isConflict());
    }

    @Test
    void refundsEachCancelledOrderOnceUntilThePaymentIsFullyRefunded() throws Exception {
        UUID checkout = openPayment(Instant.now().plusSeconds(900));
        charge(checkout, "key-00001", "SUCCESS").andExpect(status().isOk());
        UUID firstOrder = UUID.randomUUID();
        UUID secondOrder = UUID.randomUUID();

        orderCancelled(checkout, firstOrder, "100.50", RefundOutcome.SUCCESS);
        orderCancelled(checkout, firstOrder, "100.50", RefundOutcome.SUCCESS);
        awaitStatus(checkout, "PARTIALLY_REFUNDED");
        orderCancelled(checkout, secondOrder, "150.00", RefundOutcome.FAILURE);
        await().atMost(TIMEOUT)
                .untilAsserted(() -> assertThat(refundEvents(secondOrder)).containsExactly("FAILED"));
        mockMvc.perform(get("/api/v1/payments/{id}", checkout).with(asCustomer(CUSTOMER)))
                .andExpect(jsonPath("$.status").value("PARTIALLY_REFUNDED"))
                .andExpect(jsonPath("$.refundedAmount").value(100.5));

        // Coupons can make an order free; its cancellation must not get stuck
        UUID freeOrder = UUID.randomUUID();
        orderCancelled(checkout, freeOrder, "0.00", RefundOutcome.SUCCESS);
        await().atMost(TIMEOUT)
                .untilAsserted(() -> assertThat(refundEvents(freeOrder)).containsExactly("SUCCEEDED"));

        // A failed refund stays owed: the customer retries, first without an answer, then successfully
        retryRefund(secondOrder, "someone-else", "key-00001", "SUCCESS").andExpect(status().isNotFound());
        retryRefund(secondOrder, CUSTOMER, "key-00001", "TIMEOUT")
                .andExpect(jsonPath("$.status").value("PROCESSING"));
        retryRefund(secondOrder, CUSTOMER, "key-00001", "SUCCESS").andExpect(status().isConflict());
        for (int request = 0; request < 2; request++) {
            retryRefund(secondOrder, CUSTOMER, "key-00002", "SUCCESS")
                    .andExpect(jsonPath("$.status").value("SUCCEEDED"));
        }
        retryRefund(secondOrder, CUSTOMER, "key-00003", "SUCCESS").andExpect(status().isConflict());
        awaitStatus(checkout, "REFUNDED");
        assertThat(refundEvents(firstOrder)).containsExactly("SUCCEEDED");
        assertThat(refundEvents(secondOrder)).containsExactly("FAILED", "PROCESSING", "SUCCEEDED");
    }

    @Test
    void aFailedRefundIsRetriedByItselfUntilItSucceedsOrIsGivenUp() {
        UUID recovers = failedRefund();
        makeRetryDue(recovers);
        refundOrder.retryDue(SimulatedOutcome.SUCCESS);
        refundOrder.retryDue(SimulatedOutcome.SUCCESS);
        assertThat(refundEvents(recovers)).containsExactly("FAILED", "SUCCEEDED");

        double givenUpBefore =
                meterRegistry.get("apirat.refunds.given.up").gauge().value();
        UUID neverRecovers = failedRefund();
        for (int attempts = 1; attempts <= 5; attempts++) {
            refundOrder.retryDue(SimulatedOutcome.FAILURE);
            assertThat(refundEvents(neverRecovers)).as("not before its time").hasSize(attempts);
            makeRetryDue(neverRecovers);
            refundOrder.retryDue(SimulatedOutcome.FAILURE);
        }
        makeRetryDue(neverRecovers);
        refundOrder.retryDue(SimulatedOutcome.FAILURE);
        assertThat(refundEvents(neverRecovers)).hasSize(6).containsOnly("FAILED");
        assertThat(meterRegistry.get("apirat.refunds.given.up").gauge().value()).isEqualTo(givenUpBefore + 1);
    }

    @Test
    void aReturnedOrderIsRefundedOnceLikeACancelledOne() throws Exception {
        UUID order = UUID.randomUUID();
        UUID checkout = openPayment(Instant.now().plusSeconds(900));
        charge(checkout, "key-00001", "SUCCESS").andExpect(status().isOk());
        UUID eventId = UUID.randomUUID();
        String message = jsonMapper.writeValueAsString(new EventEnvelope<>(
                eventId,
                OrderReturnedEvent.TOPIC,
                1,
                Instant.now(),
                null,
                new OrderReturnedEvent(
                        order, checkout, new BigDecimal("250.50"), RefundOutcome.SUCCESS, false, null, Instant.now())));
        kafkaTemplate.send(OrderReturnedEvent.TOPIC, order.toString(), message).join();
        kafkaTemplate.send(OrderReturnedEvent.TOPIC, order.toString(), message).join();
        await().atMost(TIMEOUT)
                .untilAsserted(() -> assertThat(refundEvents(order)).containsExactly("SUCCEEDED"));
        assertThat(jdbcClient
                        .sql("SELECT amount FROM refunds WHERE order_id = :id")
                        .param("id", order)
                        .query(BigDecimal.class)
                        .single())
                .isEqualByComparingTo("250.50");
    }

    @Test
    void cashIsBookedOncePerParcelAlsoWhenTheReturnArrivesFirst() {
        UUID checkout = UUID.randomUUID();
        CashCollectedEvent first = cash(checkout, "100.00");
        CashCollectedEvent second = cash(checkout, "50.00");
        // The customer did not accept it, so there is nothing to refund
        orderCancelled(checkout, UUID.randomUUID(), null, RefundOutcome.SUCCESS);
        send(
                OrderReturnedEvent.TOPIC,
                first.orderId(),
                new OrderReturnedEvent(
                        first.orderId(),
                        checkout,
                        new BigDecimal("40.00"),
                        RefundOutcome.SUCCESS,
                        true,
                        first,
                        Instant.now()));
        send(CashCollectedEvent.TOPIC, first.orderId(), first);
        send(CashCollectedEvent.TOPIC, second.orderId(), second);
        send(CashCollectedEvent.TOPIC, second.orderId(), second);
        await().atMost(TIMEOUT)
                .untilAsserted(() -> assertThat(jdbcClient
                                .sql(
                                        "SELECT amount || ' ' || refunded_amount || ' ' || status FROM payments WHERE checkout_id = :id")
                                .param("id", checkout)
                                .query(String.class)
                                .optional())
                        .contains("150.00 40.00 PARTIALLY_REFUNDED"));
        assertThat(refundEvents(first.orderId())).containsExactly("SUCCEEDED");
        assertThat(jdbcClient
                        .sql("SELECT amount FROM wallet_entries WHERE reference_id = :id AND kind = 'REFUND'")
                        .param("id", first.orderId())
                        .query(BigDecimal.class)
                        .single())
                .isEqualByComparingTo("40");
    }

    private static CashCollectedEvent cash(UUID checkout, String amount) {
        return new CashCollectedEvent(
                UUID.randomUUID(), checkout, "cash-" + checkout, new BigDecimal(amount), Instant.now());
    }

    private void send(String topic, UUID key, Object event) {
        kafkaTemplate
                .send(
                        topic,
                        key.toString(),
                        jsonMapper.writeValueAsString(
                                new EventEnvelope<>(UUID.randomUUID(), topic, 1, Instant.now(), null, event)))
                .join();
    }

    private UUID failedRefund() {
        UUID order = UUID.randomUUID();
        try {
            UUID checkout = openPayment(Instant.now().plusSeconds(900));
            charge(checkout, "key-00001", "SUCCESS").andExpect(status().isOk());
            orderCancelled(checkout, order, "250.50", RefundOutcome.FAILURE);
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
        await().atMost(TIMEOUT).until(() -> refundEvents(order).size() == 1);
        return order;
    }

    private void makeRetryDue(UUID order) {
        // Not now(): the clock of the database can be a little ahead
        jdbcClient.sql("""
                        UPDATE refunds SET next_retry_at = now() - INTERVAL '1 minute'
                        WHERE order_id = :id AND next_retry_at IS NOT NULL
                        """).param("id", order).update();
    }

    @Test
    void subscriptionPurchasesArePaidLikeCheckoutsAndAReplacedOneIsRefunded() throws Exception {
        UUID paid = UUID.randomUUID();
        UUID replaced = UUID.randomUUID();
        for (UUID purchase : List.of(paid, replaced)) {
            purchaseChanged(purchase, SubscriptionPurchaseChangedEvent.Status.OPENED);
            awaitStatus(purchase, "PENDING");
            charge(purchase, "key-00001", "SUCCESS")
                    .andExpect(jsonPath("$.amount").value(129));
        }
        assertThat(decisions(paid)).containsExactly("true");

        purchaseChanged(replaced, SubscriptionPurchaseChangedEvent.Status.CANCELLED);
        awaitStatus(replaced, "REFUNDED");
        awaitStatus(paid, "SUCCEEDED");
    }

    private void purchaseChanged(UUID purchase, SubscriptionPurchaseChangedEvent.Status status) {
        kafkaTemplate
                .send(
                        SubscriptionPurchaseChangedEvent.TOPIC,
                        purchase.toString(),
                        jsonMapper.writeValueAsString(new EventEnvelope<>(
                                UUID.randomUUID(),
                                SubscriptionPurchaseChangedEvent.TOPIC,
                                1,
                                Instant.now(),
                                null,
                                new SubscriptionPurchaseChangedEvent(
                                        purchase,
                                        CUSTOMER,
                                        status,
                                        new BigDecimal("129.00"),
                                        Instant.now().plusSeconds(900),
                                        null,
                                        Instant.now()))))
                .join();
    }

    private void orderCancelled(UUID checkout, UUID order, String amount, RefundOutcome outcome) {
        kafkaTemplate
                .send(
                        OrderCancelledEvent.TOPIC,
                        order.toString(),
                        jsonMapper.writeValueAsString(new EventEnvelope<>(
                                UUID.randomUUID(),
                                OrderCancelledEvent.TOPIC,
                                1,
                                Instant.now(),
                                null,
                                new OrderCancelledEvent(
                                        order,
                                        checkout,
                                        amount == null ? null : new BigDecimal(amount),
                                        List.of(),
                                        outcome,
                                        false,
                                        Instant.now()))))
                .join();
    }

    private ResultActions retryRefund(UUID order, String sub, String key, String outcome) throws Exception {
        return mockMvc.perform(post("/api/v1/payments/refunds/{id}/retry", order)
                .with(asCustomer(sub))
                .header(HttpHeaderNames.IDEMPOTENCY_KEY, key)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"outcome\":\"%s\"}".formatted(outcome)));
    }

    private List<String> refundEvents(UUID order) {
        return jdbcClient
                .sql("""
                        SELECT payload -> 'payload' ->> 'status' FROM outbox_events
                        WHERE aggregate_id = :id ORDER BY created_at
                        """)
                .param("id", order.toString())
                .query(String.class)
                .list();
    }

    private UUID openPayment(Instant expiresAt) {
        UUID checkout = UUID.randomUUID();
        publish(checkout, Status.PENDING_PAYMENT, expiresAt);
        awaitStatus(checkout, "PENDING");
        return checkout;
    }

    private void awaitStatus(UUID checkout, String expected) {
        await().atMost(TIMEOUT)
                .untilAsserted(() -> assertThat(jdbcClient
                                .sql("SELECT status FROM payments WHERE checkout_id = :id")
                                .param("id", checkout)
                                .query(String.class)
                                .optional())
                        .contains(expected));
    }

    private void publish(UUID checkout, Status status, Instant expiresAt) {
        CheckoutStatusChangedEvent payload = new CheckoutStatusChangedEvent(
                checkout, CUSTOMER, status, new BigDecimal("250.50"), List.of(), expiresAt, Instant.now());
        kafkaTemplate
                .send(
                        CheckoutStatusChangedEvent.TOPIC,
                        checkout.toString(),
                        jsonMapper.writeValueAsString(new EventEnvelope<>(
                                UUID.randomUUID(), CheckoutStatusChangedEvent.TOPIC, 1, Instant.now(), null, payload)))
                .join();
    }

    private ResultActions charge(UUID checkout, String key, String outcome) throws Exception {
        return mockMvc.perform(post("/api/v1/payments/{id}/charge", checkout)
                .with(asCustomer(CUSTOMER))
                .header(HttpHeaderNames.IDEMPOTENCY_KEY, key)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"outcome\":\"%s\"}".formatted(outcome)));
    }

    private List<String> decisions(UUID checkout) {
        return jdbcClient
                .sql("SELECT payload -> 'payload' ->> 'succeeded' FROM outbox_events WHERE aggregate_id = :id")
                .param("id", checkout.toString())
                .query(String.class)
                .list();
    }

    private static RequestPostProcessor asCustomer(String sub) {
        return jwt().authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER")).jwt(builder -> builder.subject(sub));
    }
}
