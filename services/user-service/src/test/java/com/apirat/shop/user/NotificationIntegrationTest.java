package com.apirat.shop.user;

import static org.awaitility.Awaitility.await;
import static org.hamcrest.Matchers.contains;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.apirat.shop.contracts.events.EventEnvelope;
import com.apirat.shop.contracts.events.OrderChangedEvent;
import com.apirat.shop.contracts.events.OrderChangedEvent.Change;
import com.apirat.shop.contracts.events.OrderChangedEvent.Reason;
import com.apirat.shop.user.application.usecase.NotificationUseCase;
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
class NotificationIntegrationTest {

    private static final String URL = "/api/v1/notifications";
    /** Whole seconds: PostgreSQL does not keep nanoseconds. */
    private static final Instant START = Instant.ofEpochSecond(Instant.now().getEpochSecond() - 3600);

    private final String customer = "customer-" + UUID.randomUUID();
    private final String seller = "seller-" + UUID.randomUUID();
    private final UUID order = UUID.randomUUID();

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private JdbcClient jdbcClient;
    @Autowired
    private KafkaTemplate<String, String> kafkaTemplate;
    @Autowired
    private JsonMapper jsonMapper;
    @Autowired
    private NotificationUseCase notifications;

    @Test
    void customerAndSellerHearOnlyWhatTheyDidNotDoThemselves() throws Exception {
        UUID repeated = UUID.randomUUID();
        publish(repeated, Change.PAID, null, 1);
        publish(repeated, Change.PAID, null, 1);
        publish(UUID.randomUUID(), Change.SHIPPED, null, 2);
        publish(UUID.randomUUID(), Change.COMPLETED, null, 3);
        awaitUnread(seller, 2);

        list(customer)
                .andExpect(jsonPath("$.items[*].kind", contains("ORDER_SHIPPED")))
                .andExpect(jsonPath("$.items[0].orderId").value(order.toString()))
                .andExpect(jsonPath("$.items[0].shopName").value("Shop"))
                .andExpect(jsonPath("$.items[0].productName").value("Mug"))
                .andExpect(jsonPath("$.items[0].otherProducts").value(1));
        list(seller).andExpect(jsonPath("$.items[*].kind", contains("SALE_COMPLETED", "SALE_NEW")));
    }

    @Test
    void whatThePlatformDidIsToldToBoth() throws Exception {
        publish(UUID.randomUUID(), Change.CANCELLED, Reason.NOT_SHIPPED, 1);
        publish(UUID.randomUUID(), Change.REFUNDED, null, 2);
        awaitUnread(customer, 2);
        list(customer).andExpect(jsonPath("$.items[*].kind", contains("ORDER_REFUNDED", "ORDER_NOT_SHIPPED")));
        list(seller).andExpect(jsonPath("$.items[*].kind", contains("SALE_NOT_SHIPPED")));
    }

    @Test
    void bothFollowAReturnUntilItIsDecided() throws Exception {
        publish(UUID.randomUUID(), Change.RETURN_REQUESTED, null, 1);
        publish(UUID.randomUUID(), Change.RETURN_REFUSED, null, 2);
        publish(UUID.randomUUID(), Change.COMPLETED, Reason.RETURN_REJECTED_BY_ADMIN, 3);
        publish(UUID.randomUUID(), Change.RETURNED, Reason.RETURN_NOT_ANSWERED, 4);
        publish(UUID.randomUUID(), Change.RETURNED, null, 5);
        awaitUnread(customer, 4);
        list(customer).andExpect(jsonPath("$.items[*].kind", contains("ORDER_RETURN_ACCEPTED",
                "ORDER_RETURN_ACCEPTED", "ORDER_RETURN_REJECTED", "ORDER_RETURN_REFUSED")));
        list(seller).andExpect(jsonPath("$.items[*].kind",
                contains("SALE_RETURNED", "SALE_COMPLETED", "SALE_RETURN_REQUESTED")));
    }

    @Test
    void readingLeavesTheOnesThatArrivedMeanwhile() throws Exception {
        publish(UUID.randomUUID(), Change.SHIPPED, null, 1);
        publish(UUID.randomUUID(), Change.REFUNDED, null, 2);
        awaitUnread(customer, 2);
        mockMvc.perform(post(URL + "/read").with(as(customer, "CUSTOMER")).contentType(MediaType.APPLICATION_JSON)
                .content("{\"until\":\"%s\"}".formatted(START.plusSeconds(1)))).andExpect(status().isNoContent());
        list(customer)
                .andExpect(jsonPath("$.items[0].read").value(false))
                .andExpect(jsonPath("$.items[1].read").value(true));
        mockMvc.perform(post(URL + "/read").with(as(customer, "CUSTOMER")).contentType(MediaType.APPLICATION_JSON)
                .content("{}")).andExpect(status().isBadRequest());
        mockMvc.perform(get(URL)).andExpect(status().isUnauthorized());
        mockMvc.perform(get(URL).with(as("admin", "ADMIN"))).andExpect(status().isForbidden());
    }

    @Test
    void oldOnesAreDeleted() throws Exception {
        publish(UUID.randomUUID(), Change.SHIPPED, null, 1);
        publish(UUID.randomUUID(), Change.REFUNDED, null, 2);
        awaitUnread(customer, 2);
        jdbcClient.sql("""
                        UPDATE notifications SET created_at = created_at - INTERVAL '91 days'
                        WHERE recipient_keycloak_sub = :customer AND kind = 'ORDER_SHIPPED'
                        """)
                .param("customer", customer).update();
        notifications.deleteOld();
        list(customer).andExpect(jsonPath("$.items[*].kind", contains("ORDER_REFUNDED")));
    }

    private void publish(UUID eventId, Change change, Reason reason, int second) {
        OrderChangedEvent event = new OrderChangedEvent(order, customer, seller, "Shop", change, reason,
                List.of(new OrderChangedEvent.Item(UUID.randomUUID(), "Mug"),
                        new OrderChangedEvent.Item(UUID.randomUUID(), "Tee")),
                START.plusSeconds(second));
        kafkaTemplate.send(OrderChangedEvent.TOPIC, order.toString(), jsonMapper.writeValueAsString(
                new EventEnvelope<>(eventId, OrderChangedEvent.TOPIC, 1, Instant.now(), null, event))).join();
    }

    private void awaitUnread(String sub, int expected) {
        await().atMost(Duration.ofSeconds(30)).untilAsserted(() ->
                mockMvc.perform(get(URL + "/unread-count").with(as(sub, "CUSTOMER")))
                        .andExpect(jsonPath("$.unread").value(expected)));
    }

    private ResultActions list(String sub) throws Exception {
        return mockMvc.perform(get(URL).with(as(sub, "CUSTOMER"))).andExpect(status().isOk());
    }

    private static RequestPostProcessor as(String sub, String role) {
        return jwt().authorities(new SimpleGrantedAuthority("ROLE_" + role)).jwt(builder -> builder.subject(sub));
    }
}
