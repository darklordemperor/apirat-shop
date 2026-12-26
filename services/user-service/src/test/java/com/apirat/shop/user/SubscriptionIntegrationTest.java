package com.apirat.shop.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.apirat.shop.contracts.ContractSamples;
import com.apirat.shop.contracts.events.EventEnvelope;
import com.apirat.shop.contracts.events.PaymentDecidedEvent;
import com.apirat.shop.user.infrastructure.scheduling.SubscriptionRenewalJob;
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
@Import(UserServiceTestConfiguration.class)
class SubscriptionIntegrationTest {

    private static final Duration TIMEOUT = Duration.ofSeconds(30);

    private final String customer = "sub-" + UUID.randomUUID();

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcClient jdbcClient;

    @Autowired
    private KafkaTemplate<String, String> kafkaTemplate;

    @Autowired
    private JsonMapper jsonMapper;

    @Autowired
    private SubscriptionRenewalJob renewalJob;

    @Test
    void plansAreOfferedWithTheConfiguredPricesAndNothingIsActiveBeforePayment() throws Exception {
        overview()
                .andExpect(jsonPath("$.current").isEmpty())
                .andExpect(jsonPath("$.plans[*].monthlyPrice", contains(59, 129, 249)))
                .andExpect(jsonPath("$.plans[*].annualPrice", contains(590, 1290, 2490)))
                .andExpect(jsonPath("$.plans[*].monthlyCouponQuota", contains(2, 4, 8)))
                .andExpect(jsonPath("$.offers.length()").value(6));

        UUID purchase = purchase("SILVER", "MONTHLY");
        assertThat(eventStatuses(purchase)).containsExactly("OPENED");
        overview()
                .andExpect(jsonPath("$.current").isEmpty())
                .andExpect(jsonPath("$.pendingPurchase.id").value(purchase.toString()))
                .andExpect(jsonPath("$.pendingPurchase.kind").value("START"))
                .andExpect(jsonPath("$.pendingPurchase.amount").value(129));
        membership().andExpect(status().isNoContent());
    }

    @Test
    void aRepeatedPaymentEventStartsTheMembershipOnce() throws Exception {
        UUID purchase = purchase("SILVER", "MONTHLY");
        UUID event = UUID.randomUUID();
        decide(event, purchase, true);
        decide(event, purchase, true);
        decide(UUID.randomUUID(), purchase, true);
        awaitTier("SILVER");

        // A marker that is handled after the repeats
        UUID other = purchase("SILVER", "ANNUAL");
        decide(UUID.randomUUID(), other, true);
        await().atMost(TIMEOUT).untilAsserted(() -> assertThat(statusOf(other)).isEqualTo("PAID"));
        assertThat(terms()).isEqualTo(2);
        membership()
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tier").value("SILVER"))
                .andExpect(jsonPath("$.monthlyQuota").value(4))
                .andExpect(jsonPath("$.periodStart").exists());
    }

    @Test
    void anUpgradeAppliesAtOnceAndKeepsTheEndOfTheTerm() throws Exception {
        activate("BRONZE", "MONTHLY");
        // Half of the term has passed
        jdbcClient.sql("""
                        UPDATE subscription_terms SET starts_at = now() - INTERVAL '10 days',
                               ends_at = now() + INTERVAL '10 days'
                        WHERE user_id = (SELECT id FROM users WHERE keycloak_sub = :sub)
                        """).param("sub", customer).update();
        Instant end = termEnd();

        UUID upgrade = purchase("GOLD", "MONTHLY");
        BigDecimal amount = jdbcClient
                .sql("SELECT amount FROM subscription_purchases WHERE id = :id")
                .param("id", upgrade)
                .query(BigDecimal.class)
                .single();
        assertThat(amount).isBetween(new BigDecimal("94.99"), new BigDecimal("95.00"));
        membership().andExpect(jsonPath("$.tier").value("BRONZE"));

        decide(UUID.randomUUID(), upgrade, true);
        awaitTier("GOLD");
        assertThat(terms()).isEqualTo(1);
        assertThat(termEnd()).isEqualTo(end);
        membership().andExpect(jsonPath("$.monthlyQuota").value(8));
        startPurchase("GOLD", "ANNUAL").andExpect(status().isCreated());
    }

    @Test
    void aDowngradeWaitsForTheNextTermAndIsSoldOnce() throws Exception {
        activate("GOLD", "MONTHLY");
        UUID downgrade = purchase("BRONZE", "MONTHLY");
        decide(UUID.randomUUID(), downgrade, true);
        await().atMost(TIMEOUT)
                .untilAsserted(
                        () -> overview().andExpect(jsonPath("$.next.tier").value("BRONZE")));
        overview()
                .andExpect(jsonPath("$.current.tier").value("GOLD"))
                .andExpect(jsonPath("$.offers").isEmpty());
        membership().andExpect(jsonPath("$.tier").value("GOLD"));
        startPurchase("BRONZE", "MONTHLY").andExpect(status().isConflict());

        // The first term ends
        jdbcClient.sql("""
                        UPDATE subscription_terms SET starts_at = starts_at - INTERVAL '40 days',
                               ends_at = ends_at - INTERVAL '40 days'
                        WHERE user_id = (SELECT id FROM users WHERE keycloak_sub = :sub)
                        """).param("sub", customer).update();
        membership()
                .andExpect(jsonPath("$.tier").value("BRONZE"))
                .andExpect(jsonPath("$.monthlyQuota").value(2));
    }

    @Test
    void anotherPlanReplacesTheUnpaidOneAndALatePaymentOfItIsIgnored() throws Exception {
        UUID replaced = purchase("BRONZE", "MONTHLY");
        UUID chosen = purchase("SILVER", "MONTHLY");
        assertThat(eventStatuses(replaced)).containsExactly("OPENED", "CANCELLED");

        decide(UUID.randomUUID(), replaced, true);
        decide(UUID.randomUUID(), chosen, false);
        await().atMost(TIMEOUT).untilAsserted(() -> assertThat(statusOf(chosen)).isEqualTo("FAILED"));
        assertThat(statusOf(replaced)).isEqualTo("CANCELLED");
        assertThat(terms()).isZero();
        startPurchase("SILVER", "MONTHLY").andExpect(status().isCreated());
    }

    @Test
    void aMembershipIsRenewedFromTheWalletAfterTheCustomerWasTold() throws Exception {
        renew(true)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.type").value(containsString("no-membership")));
        activate("SILVER", "MONTHLY");
        overview()
                .andExpect(jsonPath("$.renewal.active").value(false))
                .andExpect(jsonPath("$.renewal.amount").value(129));
        renew(true).andExpect(status().isNoContent());
        renewalJob.renew();
        assertThat(news()).as("the end is far away").isEmpty();

        termEndsIn("6 days");
        renewalJob.renew();
        renewalJob.renew();
        assertThat(news()).containsExactly("MEMBERSHIP_RENEWS_SOON Silver 129.00");
        overview()
                .andExpect(jsonPath("$.renewal.active").value(true))
                .andExpect(jsonPath("$.renewal.failed").value(false));

        for (int i = 0; i < 2; i++) {
            UUID declined = chargeNow();
            overview().andExpect(jsonPath("$.pendingPurchase").isEmpty());
            decide(UUID.randomUUID(), declined, false);
            await().atMost(TIMEOUT)
                    .untilAsserted(() -> assertThat(statusOf(declined)).isEqualTo("FAILED"));
        }
        assertThat(news()).as("told once").hasSize(2).contains("MEMBERSHIP_NOT_PAID Silver 129.00");
        overview().andExpect(jsonPath("$.renewal.failed").value(true));

        decide(UUID.randomUUID(), chargeNow(), true);
        await().atMost(TIMEOUT)
                .untilAsserted(
                        () -> overview().andExpect(jsonPath("$.next.tier").value("SILVER")));
        assertThat(news()).hasSize(3).contains("MEMBERSHIP_RENEWED Silver 129.00");
        overview().andExpect(jsonPath("$.renewal.failed").value(false));
        renewalJob.renew();
        assertThat(news()).hasSize(3);
    }

    @Test
    void anUpgradeIsToldAgainAndSwitchingOffStopsTheCharge() throws Exception {
        activate("BRONZE", "MONTHLY");
        renew(true).andExpect(status().isNoContent());
        termEndsIn("6 days");
        renewalJob.renew();
        UUID upgrade = purchase("GOLD", "MONTHLY");
        dueNow();
        renewalJob.renew();
        assertThat(statusOf(upgrade)).as("the customer is paying").isEqualTo("PENDING_PAYMENT");
        decide(UUID.randomUUID(), upgrade, true);
        awaitTier("GOLD");
        renewalJob.renew();
        assertThat(news())
                .containsExactlyInAnyOrder("MEMBERSHIP_RENEWS_SOON Bronze 59.00", "MEMBERSHIP_RENEWS_SOON Gold 249.00");

        UUID charge = chargeNow();
        renew(false).andExpect(status().isNoContent());
        assertThat(eventStatuses(charge)).containsExactly("OPENED", "CANCELLED");
        overview().andExpect(jsonPath("$.renewal.active").value(false));
        renewalJob.renew();
        assertThat(news()).hasSize(2);
    }

    @Test
    void aMembershipThatWasNotPaidEnds() throws Exception {
        activate("GOLD", "ANNUAL");
        renew(true).andExpect(status().isNoContent());
        mockMvc.perform(get("/api/v1/my-data/user-service").with(asCustomer()))
                .andExpect(jsonPath("$.membershipRenewal.created_at").exists());
        termEndsIn("-3 days");
        jdbcClient
                .sql("UPDATE users SET blocked = TRUE WHERE keycloak_sub = :sub")
                .param("sub", customer)
                .update();
        renewalJob.renew();
        assertThat(news()).as("blocked").isEmpty();
        jdbcClient
                .sql("UPDATE users SET blocked = FALSE WHERE keycloak_sub = :sub")
                .param("sub", customer)
                .update();
        renewalJob.renew();
        assertThat(news()).containsExactly("MEMBERSHIP_ENDED Gold null");
        overview().andExpect(jsonPath("$.renewal").isEmpty());
    }

    private ResultActions renew(boolean active) throws Exception {
        return mockMvc.perform(put("/api/v1/subscriptions/renewal")
                .with(asCustomer())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"active\":%s}".formatted(active)));
    }

    private void termEndsIn(String interval) {
        jdbcClient.sql("""
                        UPDATE subscription_terms SET starts_at = now() - INTERVAL '25 days',
                               ends_at = now() + INTERVAL '%s'
                        WHERE user_id = (SELECT id FROM users WHERE keycloak_sub = :sub)
                        """.formatted(interval)).param("sub", customer).update();
    }

    private void dueNow() {
        jdbcClient.sql("""
                        UPDATE subscription_renewals SET next_attempt_at = now()
                        WHERE user_id = (SELECT id FROM users WHERE keycloak_sub = :sub)
                        """).param("sub", customer).update();
    }

    private UUID chargeNow() {
        dueNow();
        renewalJob.renew();
        renewalJob.renew();
        UUID purchase =
                jdbcClient.sql("""
                        SELECT p.id FROM subscription_purchases p JOIN users u ON u.id = p.user_id
                        WHERE u.keycloak_sub = :sub AND p.renewal AND p.status = 'PENDING_PAYMENT'
                        """).param("sub", customer).query(UUID.class).single();
        assertThat(jdbcClient
                        .sql(
                                "SELECT payload -> 'payload' ->> 'chargeWallet' FROM outbox_events WHERE aggregate_id = :id")
                        .param("id", purchase.toString())
                        .query(String.class)
                        .list())
                .containsExactly("true");
        return purchase;
    }

    private List<String> news() {
        return jdbcClient.sql("""
                        SELECT concat_ws(' ', kind, product_name, coalesce(price::text, 'null')) FROM notifications
                        WHERE recipient_keycloak_sub = :sub ORDER BY created_at
                        """).param("sub", customer).query(String.class).list();
    }

    @Test
    void onlyCustomersCanBuyAPlanThatExists() throws Exception {
        mockMvc.perform(get("/api/v1/subscriptions/me")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/subscriptions/me")
                        .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_SELLER"))
                                .jwt(builder -> builder.subject(customer))))
                .andExpect(status().isForbidden());
        startPurchase("PLATINUM", "MONTHLY").andExpect(status().isBadRequest());
        mockMvc.perform(post("/api/v1/subscriptions/purchases")
                        .with(asCustomer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tier\":\"GOLD\"}"))
                .andExpect(status().isBadRequest());
    }

    private void activate(String tier, String period) throws Exception {
        decide(UUID.randomUUID(), purchase(tier, period), true);
        awaitTier(tier);
    }

    private void awaitTier(String tier) {
        await().atMost(TIMEOUT)
                .untilAsserted(
                        () -> overview().andExpect(jsonPath("$.current.tier").value(tier)));
    }

    private ResultActions overview() throws Exception {
        return mockMvc.perform(get("/api/v1/subscriptions/me").with(asCustomer()))
                .andExpect(status().isOk());
    }

    private ResultActions membership() throws Exception {
        return mockMvc.perform(get("/internal/v1/memberships/me").with(asCustomer()))
                .andDo(result -> {
                    if (result.getResponse().getStatus() == 200) {
                        ContractSamples.assertAnswers(
                                "http/user-membership", result.getResponse().getContentAsString());
                    }
                });
    }

    private ResultActions startPurchase(String tier, String period) throws Exception {
        return mockMvc.perform(post("/api/v1/subscriptions/purchases")
                .with(asCustomer())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"tier\":\"%s\",\"period\":\"%s\"}".formatted(tier, period)));
    }

    private UUID purchase(String tier, String period) throws Exception {
        String body = startPurchase(tier, period)
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();
        return UUID.fromString(jsonMapper.readTree(body).path("id").asString());
    }

    private void decide(UUID eventId, UUID purchase, boolean succeeded) {
        // One key, so that the events of a test are handled in order
        kafkaTemplate
                .send(
                        PaymentDecidedEvent.TOPIC,
                        customer,
                        jsonMapper.writeValueAsString(new EventEnvelope<>(
                                eventId,
                                PaymentDecidedEvent.TOPIC,
                                1,
                                Instant.now(),
                                null,
                                new PaymentDecidedEvent(purchase, UUID.randomUUID(), succeeded, Instant.now()))))
                .join();
    }

    private String statusOf(UUID purchase) {
        return jdbcClient
                .sql("SELECT status FROM subscription_purchases WHERE id = :id")
                .param("id", purchase)
                .query(String.class)
                .single();
    }

    private long terms() {
        return jdbcClient.sql("""
                        SELECT count(*) FROM subscription_terms t JOIN users u ON u.id = t.user_id
                        WHERE u.keycloak_sub = :sub
                        """).param("sub", customer).query(Long.class).single();
    }

    private Instant termEnd() {
        return jdbcClient
                .sql("""
                        SELECT t.ends_at FROM subscription_terms t JOIN users u ON u.id = t.user_id
                        WHERE u.keycloak_sub = :sub
                        """)
                .param("sub", customer)
                .query(java.time.OffsetDateTime.class)
                .single()
                .toInstant();
    }

    private List<String> eventStatuses(UUID purchase) {
        return jdbcClient
                .sql("""
                        SELECT payload -> 'payload' ->> 'status' FROM outbox_events
                        WHERE aggregate_id = :id ORDER BY created_at
                        """)
                .param("id", purchase.toString())
                .query(String.class)
                .list();
    }

    private RequestPostProcessor asCustomer() {
        return jwt().authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER"))
                .jwt(builder -> builder.subject(customer).claim("preferred_username", customer));
    }
}
