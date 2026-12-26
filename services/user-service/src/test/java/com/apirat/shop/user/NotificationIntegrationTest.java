package com.apirat.shop.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.hasLength;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.apirat.shop.contracts.events.ChatChangedEvent;
import com.apirat.shop.contracts.events.ChatMessageSentEvent;
import com.apirat.shop.contracts.events.CouponExpiringEvent;
import com.apirat.shop.contracts.events.EventEnvelope;
import com.apirat.shop.contracts.events.ExchangeChangedEvent;
import com.apirat.shop.contracts.events.OrderChangedEvent;
import com.apirat.shop.contracts.events.OrderChangedEvent.Change;
import com.apirat.shop.contracts.events.OrderChangedEvent.Reason;
import com.apirat.shop.contracts.events.ProductNewsEvent;
import com.apirat.shop.contracts.events.ProductNewsEvent.Kind;
import com.apirat.shop.user.UserServiceTestConfiguration.FakeMailer;
import com.apirat.shop.user.UserServiceTestConfiguration.FakePushSender;
import com.apirat.shop.user.application.port.PushSender.PushMessage;
import com.apirat.shop.user.application.port.PushSender.Result;
import com.apirat.shop.user.application.usecase.NotificationUseCase;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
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
    private static final String PUSH_URL = "/api/v1/users/me/push-subscriptions";
    /** From the example in RFC 8291. */
    private static final String BROWSER_KEY =
            "BCVxsr7N_eNgVRqvHtD0zTZsEc6-VV-JvLexhqUzORcxaOzi6-AYWXvTBHm4bjyPjs7Vd8pZGH6SRpkNtoIAiw4";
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

    @Autowired
    private FakeMailer mailer;

    @Autowired
    private FakePushSender pushes;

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
    void customerAndSellerHearHowAnExchangeGoesOn() throws Exception {
        for (ExchangeChangedEvent.Status status : ExchangeChangedEvent.Status.values()) {
            ExchangeChangedEvent event = new ExchangeChangedEvent(
                    UUID.randomUUID(),
                    order,
                    customer,
                    seller,
                    "Shop",
                    UUID.randomUUID(),
                    "Tee",
                    UUID.randomUUID(),
                    UUID.randomUUID(),
                    1,
                    status,
                    false,
                    START.plusSeconds(status.ordinal()));
            kafkaTemplate
                    .send(
                            ExchangeChangedEvent.TOPIC,
                            order.toString(),
                            jsonMapper.writeValueAsString(new EventEnvelope<>(
                                    UUID.randomUUID(), ExchangeChangedEvent.TOPIC, 1, Instant.now(), null, event)))
                    .join();
        }
        awaitUnread(customer, 5);
        list(customer)
                .andExpect(jsonPath(
                        "$.items[*].kind",
                        contains(
                                "ORDER_EXCHANGE_EXPIRED",
                                "ORDER_EXCHANGE_SOLD_OUT",
                                "ORDER_EXCHANGE_REFUSED",
                                "ORDER_EXCHANGE_SHIPPED",
                                "ORDER_EXCHANGE_ACCEPTED")))
                .andExpect(jsonPath("$.items[0].productName").value("Tee"));
        awaitUnread(seller, 2);
        list(seller)
                .andExpect(jsonPath("$.items[*].kind", contains("SALE_EXCHANGE_EXPIRED", "SALE_EXCHANGE_REQUESTED")));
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
        publish(UUID.randomUUID(), Change.DELIVERED, null, 6);
        publish(UUID.randomUUID(), Change.RETURN_DELIVERED, null, 7);
        awaitUnread(customer, 5);
        awaitUnread(seller, 4);
        list(customer)
                .andExpect(jsonPath(
                        "$.items[*].kind",
                        contains(
                                "ORDER_DELIVERED",
                                "ORDER_RETURN_ACCEPTED",
                                "ORDER_RETURN_ACCEPTED",
                                "ORDER_RETURN_REJECTED",
                                "ORDER_RETURN_REFUSED")));
        list(seller)
                .andExpect(jsonPath(
                        "$.items[*].kind",
                        contains("SALE_RETURN_DELIVERED", "SALE_RETURNED", "SALE_COMPLETED", "SALE_RETURN_REQUESTED")));
    }

    @Test
    void adminsHearOfAReturnThatNeedsTheirDecision() throws Exception {
        String admin = "admin-" + UUID.randomUUID();
        String formerAdmin = "admin-" + UUID.randomUUID();
        signIn(admin, "ADMIN");
        signIn(formerAdmin, "ADMIN");
        signIn(formerAdmin, "CUSTOMER");
        publish(UUID.randomUUID(), Change.RETURN_REFUSED, null, 1);
        await().atMost(Duration.ofSeconds(30))
                .untilAsserted(() -> mockMvc.perform(get(URL).with(as(admin, "ADMIN")))
                        .andExpect(jsonPath("$.items[*].kind", contains("ADMIN_RETURN_DISPUTED")))
                        .andExpect(jsonPath("$.items[0].orderId").value(order.toString())));
        list(formerAdmin).andExpect(jsonPath("$.totalItems").value(0));
    }

    @Test
    void openPagesHearOfNewsAtOnce() throws Exception {
        MockHttpServletResponse page = mockMvc.perform(get("/api/v1/live").with(as(customer, "CUSTOMER")))
                .andExpect(request().asyncStarted())
                .andReturn()
                .getResponse();
        MockHttpServletResponse other = mockMvc.perform(get("/api/v1/live").with(as("other", "CUSTOMER")))
                .andReturn()
                .getResponse();
        UUID conversation = UUID.randomUUID();
        // Again and again, because only what comes after the listener has started counts
        await().atMost(Duration.ofSeconds(30))
                .pollInterval(Duration.ofMillis(300))
                .untilAsserted(() -> {
                    publish(UUID.randomUUID(), Change.SHIPPED, null, 1);
                    kafkaTemplate
                            .send(
                                    ChatChangedEvent.TOPIC,
                                    "chat",
                                    jsonMapper.writeValueAsString(new EventEnvelope<>(
                                            UUID.randomUUID(),
                                            ChatChangedEvent.TOPIC,
                                            1,
                                            Instant.now(),
                                            null,
                                            new ChatChangedEvent(customer, seller, UUID.randomUUID(), conversation))))
                            .join();
                    assertThat(page.getContentAsString())
                            .contains("event:notification", "event:chat", conversation.toString());
                });
        assertThat(page.getContentType()).startsWith("text/event-stream");
        assertThat(other.getContentAsString()).doesNotContain("event:");
    }

    @Test
    void customersGetEmailsAboutTheirOrdersUntilTheySwitchThemOff() throws Exception {
        String address = customer + "@apirat.local";
        signIn(customer, "CUSTOMER");
        mailer.refused = address;
        publish(UUID.randomUUID(), Change.PAID, null, 1);
        await().atMost(Duration.ofSeconds(30)).until(() -> attempts() == 1);
        assertThat(mailer.sentTo(address)).isEmpty();

        // Tried again a minute later
        mailer.refused = "";
        jdbcClient
                .sql("UPDATE waiting_emails SET next_attempt_at = now() WHERE recipient_keycloak_sub = :sub")
                .param("sub", customer)
                .update();
        await().atMost(Duration.ofSeconds(30))
                .until(() -> mailer.sentTo(address).size() == 1);
        assertThat(mailer.sentTo(address).getFirst().subject())
                .contains("ชำระเงิน", order.toString().substring(0, 8).toUpperCase());
        assertThat(mailer.sentTo(address).getFirst().text())
                .contains("Shop", "Mug และอีก", "฿1,234.50", "http://localhost:4200/orders");

        changeSettings(true, "en").andExpect(status().isNoContent());
        publish(UUID.randomUUID(), Change.DELIVERED, null, 2);
        publish(UUID.randomUUID(), Change.SHIPPED, null, 3);
        await().atMost(Duration.ofSeconds(30))
                .until(() -> mailer.sentTo(address).size() == 2);
        assertThat(mailer.sentTo(address).getLast().subject()).contains("on its way");

        changeSettings(false, "en").andExpect(status().isNoContent());
        changeSettings(false, "de").andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/v1/users/me/message-settings").with(as(customer, "CUSTOMER")))
                .andExpect(jsonPath("$.orderEmails").value(false))
                .andExpect(jsonPath("$.language").value("en"));
        publish(UUID.randomUUID(), Change.REFUNDED, null, 4);
        awaitUnread(customer, 3);
        await().atMost(Duration.ofSeconds(30)).until(() -> attempts() == null);
        assertThat(mailer.sentTo(address)).hasSize(2);
    }

    @Test
    void browsersShowNewsWhileTheWebsiteIsClosed() throws Exception {
        signIn(customer, "CUSTOMER");
        String phone = "https://fcm.googleapis.com/fcm/send/" + UUID.randomUUID();
        String laptop = "https://updates.push.services.mozilla.com/wpush/v2/" + UUID.randomUUID();
        subscribe(customer, phone, BROWSER_KEY, "th").andExpect(status().isNoContent());
        subscribe(customer, laptop, BROWSER_KEY, "en").andExpect(status().isNoContent());
        mockMvc.perform(get(PUSH_URL).with(as(customer, "CUSTOMER")))
                .andExpect(jsonPath("$.publicKey").value(hasLength(87)))
                .andExpect(jsonPath("$.endpoints", containsInAnyOrder(phone, laptop)));
        pushes.answers.put(laptop, Result.TRY_LATER);
        publish(UUID.randomUUID(), Change.SHIPPED, null, 1);

        await().atMost(Duration.ofSeconds(30)).until(() -> pushes.sentTo(phone).size() == 1);
        PushMessage shown = pushes.sentTo(phone).getFirst();
        assertThat(shown.title()).isEqualTo("ร้านส่งสินค้าแล้ว");
        assertThat(shown.body()).isEqualTo("Mug และอีก 1 รายการ · Shop");
        assertThat(shown.url()).isEqualTo("/orders");
        await().atMost(Duration.ofSeconds(30)).until(() -> waitingPushes("attempts = 1") == 1);
        pushes.answers.put(laptop, Result.SENT);
        jdbcClient.sql("UPDATE waiting_pushes SET next_attempt_at = now()").update();
        await().atMost(Duration.ofSeconds(30)).until(() -> pushes.sentTo(laptop).size() == 1);
        assertThat(pushes.sentTo(laptop).getFirst().url()).isEqualTo("/en/orders");

        // Switched off in the browser, which only the push service knows
        pushes.answers.put(phone, Result.SUBSCRIPTION_ENDED);
        // Somebody else uses the laptop now
        signIn("other-" + customer, "CUSTOMER");
        subscribe("other-" + customer, laptop, BROWSER_KEY, "en").andExpect(status().isNoContent());
        publish(UUID.randomUUID(), Change.DELIVERED, null, 2);
        await().atMost(Duration.ofSeconds(30))
                .untilAsserted(() -> mockMvc.perform(get(PUSH_URL).with(as(customer, "CUSTOMER")))
                        .andExpect(jsonPath("$.endpoints").isEmpty()));
        awaitUnread(customer, 2);
        assertThat(pushes.sentTo(laptop)).hasSize(1);
        assertThat(waitingPushes("TRUE")).isZero();
    }

    @Test
    void onlySubscriptionsOfRealBrowsersAreAccepted() throws Exception {
        signIn(customer, "CUSTOMER");
        for (String endpoint : List.of(
                "http://fcm.googleapis.com/x",
                "https://localhost/x",
                "https://10.0.0.1/x",
                "https://evilfcm.googleapis.com.example.org/x",
                "https://notfcm.googleapis.com/x",
                "https://fcm.googleapis.com:8443/x",
                "https://me@fcm.googleapis.com/x",
                "not an address")) {
            subscribe(customer, endpoint, BROWSER_KEY, "th").andExpect(status().isConflict());
        }
        String endpoint = "https://web.push.apple.com/" + UUID.randomUUID();
        subscribe(customer, endpoint, "AAAA", "th").andExpect(status().isConflict());
        subscribe(customer, endpoint, BROWSER_KEY, "de").andExpect(status().isBadRequest());
        for (int i = 0; i < 12; i++) {
            subscribe(customer, endpoint + i, BROWSER_KEY, "th").andExpect(status().isNoContent());
        }
        mockMvc.perform(get(PUSH_URL).with(as(customer, "CUSTOMER")))
                .andExpect(jsonPath("$.endpoints.length()").value(10));
    }

    private ResultActions subscribe(String sub, String endpoint, String key, String language) throws Exception {
        return mockMvc.perform(post(PUSH_URL)
                .with(as(sub, "CUSTOMER"))
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"endpoint":"%s","expirationTime":null,"language":"%s",
                         "keys":{"p256dh":"%s","auth":"BTBZMqHH6r4Tts7J_aSIgg"}}
                        """.formatted(endpoint, language, key)));
    }

    private int waitingPushes(String condition) {
        return jdbcClient
                .sql("""
                        SELECT count(*) FROM waiting_pushes w JOIN notifications n ON n.id = w.notification_id
                        WHERE n.recipient_keycloak_sub = :sub AND\s""" + condition)
                .param("sub", customer)
                .query(Integer.class)
                .single();
    }

    /** Of the only email that waits, or null. */
    private Integer attempts() {
        return jdbcClient
                .sql("SELECT attempts FROM waiting_emails WHERE recipient_keycloak_sub = :sub")
                .param("sub", customer)
                .query(Integer.class)
                .optional()
                .orElse(null);
    }

    private ResultActions changeSettings(boolean orderEmails, String language) throws Exception {
        return mockMvc.perform(put("/api/v1/users/me/message-settings")
                .with(as(customer, "CUSTOMER"))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"orderEmails\":%b,\"language\":\"%s\"}".formatted(orderEmails, language)));
    }

    private void signIn(String sub, String role) throws Exception {
        mockMvc.perform(get("/api/v1/users/me")
                        .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_" + role))
                                .jwt(builder ->
                                        builder.subject(sub).claim("realm_access", Map.of("roles", List.of(role))))))
                .andExpect(status().isOk());
    }

    @Test
    void newsAboutAProductReachesEverybodyItIsMeantFor() throws Exception {
        UUID repeated = UUID.randomUUID();
        for (int i = 0; i < 2; i++) {
            ProductNewsEvent event = new ProductNewsEvent(
                    List.of(customer, seller),
                    Kind.PRICE_DROPPED,
                    UUID.randomUUID(),
                    "mug-1",
                    "Mug",
                    "Shop",
                    new BigDecimal("99.50"),
                    START);
            kafkaTemplate
                    .send(
                            ProductNewsEvent.TOPIC,
                            "mug",
                            jsonMapper.writeValueAsString(new EventEnvelope<>(
                                    repeated, ProductNewsEvent.TOPIC, 1, Instant.now(), null, event)))
                    .join();
        }
        awaitUnread(customer, 1);
        awaitUnread(seller, 1);
        list(customer)
                .andExpect(jsonPath("$.items[0].kind").value("WISH_PRICE_DROPPED"))
                .andExpect(jsonPath("$.items[0].productSlug").value("mug-1"))
                .andExpect(jsonPath("$.items[0].price").value(99.5));
    }

    @Test
    void lowStockIsForWhoeverLooksAfterTheProductsAndAReminderForTheCustomer() throws Exception {
        for (Kind kind : List.of(Kind.LOW_STOCK, Kind.REVIEW_REMINDER)) {
            String recipient = kind == Kind.LOW_STOCK ? seller : customer;
            kafkaTemplate
                    .send(
                            ProductNewsEvent.TOPIC,
                            "mug",
                            jsonMapper.writeValueAsString(new EventEnvelope<>(
                                    UUID.randomUUID(),
                                    ProductNewsEvent.TOPIC,
                                    1,
                                    Instant.now(),
                                    null,
                                    new ProductNewsEvent(
                                            List.of(recipient),
                                            kind,
                                            UUID.randomUUID(),
                                            "mug-1",
                                            "Mug",
                                            "Shop",
                                            new BigDecimal("99.50"),
                                            START))))
                    .join();
            awaitUnread(recipient, 1);
        }
        list(seller).andExpect(jsonPath("$.items[0].kind").value("PRODUCT_LOW_STOCK"));
        list(customer).andExpect(jsonPath("$.items[0].kind").value("REVIEW_REMINDER"));
    }

    @Test
    void aCashOrderIsNewsForTheSellerAndItsReturnedParcelForTheCustomer() throws Exception {
        publish(UUID.randomUUID(), Change.CONFIRMED, null, 1);
        awaitUnread(seller, 1);
        publish(UUID.randomUUID(), Change.CANCELLED, Reason.NOT_ACCEPTED, 2);
        awaitUnread(customer, 1);
        awaitUnread(seller, 1);
        list(seller).andExpect(jsonPath("$.items[0].kind").value("SALE_NEW"));
        list(customer).andExpect(jsonPath("$.items[0].kind").value("ORDER_NOT_ACCEPTED"));
    }

    @Test
    void aCouponThatExpiresSoonIsNews() throws Exception {
        CouponExpiringEvent event = new CouponExpiringEvent(List.of(customer), "SAVE10", START.plusSeconds(60), START);
        kafkaTemplate
                .send(
                        CouponExpiringEvent.TOPIC,
                        "SAVE10",
                        jsonMapper.writeValueAsString(new EventEnvelope<>(
                                UUID.randomUUID(), CouponExpiringEvent.TOPIC, 1, Instant.now(), null, event)))
                .join();
        awaitUnread(customer, 1);
        list(customer)
                .andExpect(jsonPath("$.items[0].kind").value("COUPON_EXPIRES"))
                .andExpect(jsonPath("$.items[0].productName").value("SAVE10"));
    }

    @Test
    void anUnreadChatMessageIsNews() throws Exception {
        for (boolean fromShop : new boolean[] {true, false}) {
            String recipient = fromShop ? customer : seller;
            kafkaTemplate
                    .send(
                            ChatMessageSentEvent.TOPIC,
                            "chat",
                            jsonMapper.writeValueAsString(new EventEnvelope<>(
                                    UUID.randomUUID(),
                                    ChatMessageSentEvent.TOPIC,
                                    1,
                                    Instant.now(),
                                    null,
                                    new ChatMessageSentEvent(recipient, fromShop, UUID.randomUUID(), "Shop", START))))
                    .join();
            awaitUnread(recipient, 1);
        }
        list(customer).andExpect(jsonPath("$.items[0].kind").value("CHAT_FROM_SHOP"));
    }

    @Test
    void readingLeavesTheOnesThatArrivedMeanwhile() throws Exception {
        publish(UUID.randomUUID(), Change.SHIPPED, null, 1);
        publish(UUID.randomUUID(), Change.REFUNDED, null, 2);
        awaitUnread(customer, 2);
        mockMvc.perform(post(URL + "/read")
                        .with(as(customer, "CUSTOMER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"until\":\"%s\"}".formatted(START.plusSeconds(1))))
                .andExpect(status().isNoContent());
        list(customer)
                .andExpect(jsonPath("$.items[0].read").value(false))
                .andExpect(jsonPath("$.items[1].read").value(true));
        mockMvc.perform(post(URL + "/read")
                        .with(as(customer, "CUSTOMER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get(URL)).andExpect(status().isUnauthorized());
    }

    @Test
    void oldOnesAreDeleted() throws Exception {
        publish(UUID.randomUUID(), Change.SHIPPED, null, 1);
        publish(UUID.randomUUID(), Change.REFUNDED, null, 2);
        awaitUnread(customer, 2);
        jdbcClient.sql("""
                        UPDATE notifications SET created_at = created_at - INTERVAL '91 days'
                        WHERE recipient_keycloak_sub = :customer AND kind = 'ORDER_SHIPPED'
                        """).param("customer", customer).update();
        notifications.deleteOld();
        list(customer).andExpect(jsonPath("$.items[*].kind", contains("ORDER_REFUNDED")));
    }

    private void publish(UUID eventId, Change change, Reason reason, int second) {
        OrderChangedEvent event = new OrderChangedEvent(
                order,
                customer,
                seller,
                "Shop",
                change,
                reason,
                List.of(
                        new OrderChangedEvent.Item(UUID.randomUUID(), "Mug"),
                        new OrderChangedEvent.Item(UUID.randomUUID(), "Tee")),
                change == Change.PAID ? new BigDecimal("1234.50") : null,
                START.plusSeconds(second));
        kafkaTemplate
                .send(
                        OrderChangedEvent.TOPIC,
                        order.toString(),
                        jsonMapper.writeValueAsString(
                                new EventEnvelope<>(eventId, OrderChangedEvent.TOPIC, 1, Instant.now(), null, event)))
                .join();
    }

    private void awaitUnread(String sub, int expected) {
        await().atMost(Duration.ofSeconds(30))
                .untilAsserted(() -> mockMvc.perform(get(URL + "/unread-count").with(as(sub, "CUSTOMER")))
                        .andExpect(jsonPath("$.unread").value(expected)));
    }

    private ResultActions list(String sub) throws Exception {
        return mockMvc.perform(get(URL).with(as(sub, "CUSTOMER"))).andExpect(status().isOk());
    }

    private static RequestPostProcessor as(String sub, String role) {
        return jwt().authorities(new SimpleGrantedAuthority("ROLE_" + role)).jwt(builder -> builder.subject(sub));
    }
}
