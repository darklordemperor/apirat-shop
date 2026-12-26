package com.apirat.shop.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.apirat.shop.contracts.events.SellerApprovedEvent;
import com.apirat.shop.contracts.events.UserBlockedEvent;
import com.apirat.shop.contracts.http.HttpHeaderNames;
import com.apirat.shop.user.UserServiceTestConfiguration.FakeIdentityProvider;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.testcontainers.kafka.KafkaContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

// Traces are followed, but not sent anywhere
@SpringBootTest(properties = {"management.tracing.export.enabled=true", "management.tracing.export.otlp.enabled=false"})
@AutoConfigureMockMvc
@Import(UserServiceTestConfiguration.class)
class SellerOnboardingIntegrationTest {

    private static final String VALID_APPLICATION = """
            {"shopName":"  Nicha Tech  ","description":"Keyboards","phone":"0812345678","pickupAddress":"1 Rama IV, Bangkok"}
            """;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcClient jdbcClient;

    @Autowired
    private FakeIdentityProvider identityProvider;

    @Autowired
    private KafkaContainer kafka;

    @Autowired
    private JsonMapper jsonMapper;

    @AfterEach
    void restoreIdentityProvider() {
        identityProvider.unavailable = false;
    }

    @Test
    void approvalGrantsSellerRoleAndPublishesEvent() throws Exception {
        String sub = newSub();
        mockMvc.perform(get("/api/v1/seller-applications/me").with(customer(sub)))
                .andExpect(status().isNoContent());

        String applicationId = submit(sub);

        mockMvc.perform(get("/api/v1/admin/seller-applications")
                        .param("status", "PENDING")
                        .param("limit", "100")
                        .with(admin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.application.id=='%s')].username".formatted(applicationId))
                        .value(sub));

        mockMvc.perform(post("/api/v1/admin/seller-applications/{id}/approve", applicationId)
                        .header(HttpHeaderNames.X_REQUEST_ID, "req-approve-0001")
                        .with(admin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED"));

        assertThat(identityProvider.sellers).contains(sub);
        JsonNode event = awaitEvent(SellerApprovedEvent.TOPIC, sub);
        assertThat(event.path("requestId").asString()).isEqualTo("req-approve-0001");
        assertThat(event.path("payload").path("shopId").asString()).isEqualTo(applicationId);
        assertThat(event.path("payload").path("shopName").asString()).isEqualTo("Nicha Tech");

        // A second review of the same application is refused
        mockMvc.perform(post("/api/v1/admin/seller-applications/{id}/approve", applicationId)
                        .with(admin()))
                .andExpect(status().isConflict());
        // ... and an approved seller cannot open a second shop
        mockMvc.perform(submission(sub, VALID_APPLICATION)).andExpect(status().isConflict());
    }

    @Test
    void rejectedApplicantSeesReasonAndMayApplyAgain() throws Exception {
        String sub = newSub();
        String applicationId = submit(sub);
        mockMvc.perform(submission(sub, VALID_APPLICATION)).andExpect(status().isConflict());

        mockMvc.perform(post("/api/v1/admin/seller-applications/{id}/reject", applicationId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"Address is incomplete\"}")
                        .with(admin()))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/seller-applications/me").with(customer(sub)))
                .andExpect(jsonPath("$.status").value("REJECTED"))
                .andExpect(jsonPath("$.rejectionReason").value("Address is incomplete"));
        mockMvc.perform(get("/api/v1/notifications").with(customer(sub)))
                .andExpect(jsonPath("$.items[0].kind").value("SHOP_REJECTED"))
                .andExpect(jsonPath("$.items[0].shopName").value("Nicha Tech"));
        assertThat(identityProvider.sellers).doesNotContain(sub);

        mockMvc.perform(submission(sub, VALID_APPLICATION)).andExpect(status().isCreated());
    }

    @Test
    void approvalRollsBackWhenIdentityProviderFails() throws Exception {
        String sub = newSub();
        String applicationId = submit(sub);

        identityProvider.unavailable = true;
        mockMvc.perform(post("/api/v1/admin/seller-applications/{id}/approve", applicationId)
                        .with(admin()))
                .andExpect(status().isServiceUnavailable());

        mockMvc.perform(get("/api/v1/seller-applications/me").with(customer(sub)))
                .andExpect(jsonPath("$.status").value("PENDING"));
        assertThat(outboxCount(sub)).isZero();

        identityProvider.unavailable = false;
        mockMvc.perform(post("/api/v1/admin/seller-applications/{id}/approve", applicationId)
                        .with(admin()))
                .andExpect(status().isOk());
    }

    @Test
    void invalidApplicationReturnsFieldErrors() throws Exception {
        mockMvc.perform(submission(newSub(), """
                        {"shopName":" ","description":"x","phone":"abc","pickupAddress":"y"}
                        """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.shopName").exists())
                .andExpect(jsonPath("$.errors.phone").exists())
                .andExpect(jsonPath("$.requestId").exists());
    }

    @Test
    void reviewEndpointsRequireAdmin() throws Exception {
        String sub = newSub();
        String applicationId = submit(sub);
        mockMvc.perform(post("/api/v1/admin/seller-applications/{id}/approve", applicationId)
                        .with(customer(sub)))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/v1/admin/seller-applications/{id}/approve", UUID.randomUUID())
                        .with(admin()))
                .andExpect(status().isNotFound());
    }

    @Test
    void blockDisablesLoginPublishesEventOnceAndCanBeReversed() throws Exception {
        String sub = newSub();
        String applicationId = submit(sub);
        String userId = userIdOf(sub);

        setBlocked(userId, true)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.blocked").value(true));
        setBlocked(userId, true).andExpect(status().isOk());

        assertThat(identityProvider.loginEnabled).containsEntry(sub, false);
        assertThat(outboxCount(sub)).isEqualTo(1);
        JsonNode event = awaitEvent(UserBlockedEvent.TOPIC, sub);
        assertThat(event.path("payload").path("blocked").asBoolean()).isTrue();

        mockMvc.perform(submission(sub, VALID_APPLICATION)).andExpect(status().isForbidden());
        mockMvc.perform(post("/api/v1/admin/seller-applications/{id}/approve", applicationId)
                        .with(admin()))
                .andExpect(status().isConflict());

        setBlocked(userId, false)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.blocked").value(false));
        assertThat(identityProvider.loginEnabled).containsEntry(sub, true);

        // Repeating the block was no new action
        assertThat(actionsOn(userId)).containsExactly("USER_BLOCKED:Sold fakes", "USER_UNBLOCKED:null");
        mockMvc.perform(get("/api/v1/admin/actions/user-service")
                        .param("size", "1")
                        .with(admin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].adminName").isNotEmpty())
                .andExpect(jsonPath("$.items[0].targetName").isNotEmpty());
        mockMvc.perform(get("/api/v1/admin/actions/user-service")
                        .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_SELLER"))))
                .andExpect(status().isForbidden());
    }

    /** The event is sent later by another thread, and still belongs to the trace of the request. */
    @Test
    void eventsContinueTheTraceOfTheRequest() throws Exception {
        String sub = newSub();
        submit(sub);
        String trace = UUID.randomUUID().toString().replace("-", "");
        mockMvc.perform(patch("/api/v1/admin/users/{id}/block", userIdOf(sub))
                        .header("traceparent", "00-" + trace + "-00f067aa0ba902b7-01")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"blocked\":true,\"reason\":\"Sold fakes\"}")
                        .with(admin()))
                .andExpect(status().isOk());

        var headers = awaitRecord(UserBlockedEvent.TOPIC, sub).headers();
        assertThat(new String(headers.lastHeader("traceparent").value(), StandardCharsets.UTF_8))
                .startsWith("00-" + trace + "-");
    }

    private List<String> actionsOn(String targetId) {
        return jdbcClient.sql("""
                        SELECT action || ':' || COALESCE(reason, 'null') FROM admin_actions
                        WHERE target_id = CAST(:id AS UUID) ORDER BY created_at
                        """).param("id", targetId).query(String.class).list();
    }

    @Test
    void adminAccountsCannotBeBlocked() throws Exception {
        String sub = newSub();
        submit(sub);
        identityProvider.admins.add(sub);

        setBlocked(userIdOf(sub), true).andExpect(status().isConflict());
        assertThat(identityProvider.loginEnabled).doesNotContainKey(sub);
        assertThat(actionsOn(userIdOf(sub))).isEmpty();
        mockMvc.perform(patch("/api/v1/admin/users/{id}/block", userIdOf(sub))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"blocked\":true,\"reason\":\" \"}")
                        .with(admin()))
                .andExpect(status().isBadRequest());
        mockMvc.perform(patch("/api/v1/admin/users/{id}/block", userIdOf(sub))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}")
                        .with(admin()))
                .andExpect(status().isBadRequest());
    }

    private org.springframework.test.web.servlet.ResultActions setBlocked(String userId, boolean blocked)
            throws Exception {
        return mockMvc.perform(patch("/api/v1/admin/users/{id}/block", userId)
                .contentType(MediaType.APPLICATION_JSON)
                .content(blocked ? "{\"blocked\":true,\"reason\":\"Sold fakes\"}" : "{\"blocked\":false}")
                .with(admin()));
    }

    private String submit(String sub) throws Exception {
        String body = mockMvc.perform(submission(sub, VALID_APPLICATION))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andReturn()
                .getResponse()
                .getContentAsString();
        return jsonMapper.readTree(body).path("id").asString();
    }

    private org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder submission(
            String sub, String body) {
        return post("/api/v1/seller-applications")
                .contentType(MediaType.APPLICATION_JSON)
                .content(body)
                .with(customer(sub));
    }

    private long outboxCount(String sub) {
        return jdbcClient
                .sql("SELECT count(*) FROM outbox_events WHERE payload -> 'payload' ->> 'keycloakSub' = :sub")
                .param("sub", sub)
                .query(Long.class)
                .single();
    }

    private String userIdOf(String sub) {
        return jdbcClient
                .sql("SELECT id FROM users WHERE keycloak_sub = :sub")
                .param("sub", sub)
                .query(UUID.class)
                .single()
                .toString();
    }

    private JsonNode awaitEvent(String topic, String sub) {
        return jsonMapper.readTree(awaitRecord(topic, sub).value());
    }

    private ConsumerRecord<String, String> awaitRecord(String topic, String sub) {
        Map<String, Object> config = Map.of(
                ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG,
                kafka.getBootstrapServers(),
                ConsumerConfig.GROUP_ID_CONFIG,
                "test-" + UUID.randomUUID(),
                ConsumerConfig.AUTO_OFFSET_RESET_CONFIG,
                "earliest");
        List<String> seen = new ArrayList<>();
        try (var consumer = new KafkaConsumer<>(config, new StringDeserializer(), new StringDeserializer())) {
            consumer.subscribe(List.of(topic));
            long deadline = System.nanoTime() + Duration.ofSeconds(30).toNanos();
            while (System.nanoTime() < deadline) {
                for (var consumed : consumer.poll(Duration.ofMillis(500))) {
                    seen.add(consumed.value());
                    JsonNode event = jsonMapper.readTree(consumed.value());
                    if (sub.equals(event.path("payload").path("keycloakSub").asString())) {
                        return consumed;
                    }
                }
            }
        }
        throw new AssertionError("No event for " + sub + " on " + topic + "; saw " + seen);
    }

    private static String newSub() {
        return "sub-" + UUID.randomUUID();
    }

    private static RequestPostProcessor customer(String sub) {
        return jwt().authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER"))
                .jwt(builder -> builder.subject(sub).claim("preferred_username", sub));
    }

    private static RequestPostProcessor admin() {
        return jwt().authorities(new SimpleGrantedAuthority("ROLE_ADMIN")).jwt(builder -> builder.subject("sub-admin"));
    }
}
