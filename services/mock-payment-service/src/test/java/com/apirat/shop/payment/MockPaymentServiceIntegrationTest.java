package com.apirat.shop.payment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.apirat.shop.contracts.events.CheckoutStatusChangedEvent;
import com.apirat.shop.contracts.events.CheckoutStatusChangedEvent.Status;
import com.apirat.shop.contracts.events.EventEnvelope;
import com.apirat.shop.contracts.http.HttpHeaderNames;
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

@SpringBootTest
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
        mockMvc.perform(post("/api/v1/payments/{id}/charge", checkout).with(asCustomer(CUSTOMER))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"outcome\":\"SUCCESS\"}"))
                .andExpect(status().isBadRequest());

        for (int request = 0; request < 2; request++) {
            charge(checkout, "key-00001", "SUCCESS").andExpect(status().isOk())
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

    private UUID openPayment(Instant expiresAt) {
        UUID checkout = UUID.randomUUID();
        publish(checkout, Status.PENDING_PAYMENT, expiresAt);
        awaitStatus(checkout, "PENDING");
        return checkout;
    }

    private void awaitStatus(UUID checkout, String expected) {
        await().atMost(TIMEOUT).untilAsserted(() -> assertThat(
                jdbcClient.sql("SELECT status FROM payments WHERE checkout_id = :id")
                        .param("id", checkout).query(String.class).optional()).contains(expected));
    }

    private void publish(UUID checkout, Status status, Instant expiresAt) {
        CheckoutStatusChangedEvent payload = new CheckoutStatusChangedEvent(
                checkout, CUSTOMER, status, new BigDecimal("250.50"), List.of(), expiresAt, Instant.now());
        kafkaTemplate.send(CheckoutStatusChangedEvent.TOPIC, checkout.toString(), jsonMapper.writeValueAsString(
                new EventEnvelope<>(UUID.randomUUID(), CheckoutStatusChangedEvent.TOPIC, 1, Instant.now(), null,
                        payload))).join();
    }

    private ResultActions charge(UUID checkout, String key, String outcome) throws Exception {
        return mockMvc.perform(post("/api/v1/payments/{id}/charge", checkout).with(asCustomer(CUSTOMER))
                .header(HttpHeaderNames.IDEMPOTENCY_KEY, key)
                .contentType(MediaType.APPLICATION_JSON).content("{\"outcome\":\"%s\"}".formatted(outcome)));
    }

    private List<String> decisions(UUID checkout) {
        return jdbcClient.sql("SELECT payload -> 'payload' ->> 'succeeded' FROM outbox_events WHERE aggregate_id = :id")
                .param("id", checkout.toString()).query(String.class).list();
    }

    private static RequestPostProcessor asCustomer(String sub) {
        return jwt().authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER")).jwt(builder -> builder.subject(sub));
    }
}
