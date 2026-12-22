package com.apirat.shop.order;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.is;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.apirat.shop.contracts.events.EventEnvelope;
import com.apirat.shop.contracts.events.PaymentDecidedEvent;
import com.apirat.shop.contracts.events.StockReservationDecidedEvent;
import com.apirat.shop.contracts.http.HttpHeaderNames;
import com.apirat.shop.order.OrderServiceTestConfiguration.FakeDownstream;
import com.apirat.shop.order.application.usecase.CheckoutUseCase;
import com.apirat.shop.order.domain.model.VariantSnapshot;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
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
@Import(OrderServiceTestConfiguration.class)
class CheckoutIntegrationTest {

    private static final Duration TIMEOUT = Duration.ofSeconds(30);

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private JdbcClient jdbcClient;
    @Autowired
    private KafkaTemplate<String, String> kafkaTemplate;
    @Autowired
    private JsonMapper jsonMapper;
    @Autowired
    private FakeDownstream downstream;
    @Autowired
    private CheckoutUseCase checkoutUseCase;

    private final String customer = "customer-" + UUID.randomUUID();

    @Test
    void cartRequiresCustomerRoleAndShowsCurrentPriceAndStock() throws Exception {
        mockMvc.perform(get("/api/v1/cart"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().exists(HttpHeaderNames.X_REQUEST_ID));
        mockMvc.perform(get("/api/v1/cart").with(asCustomer(customer))).andExpect(jsonPath("$.shops").isEmpty());

        VariantSnapshot shirt = variant(UUID.randomUUID(), "100.00", "40.00");
        addToCart(shirt, 60);
        addToCart(shirt, 60); // Capped, not rejected
        downstream.stock.put(shirt.variantId(), 7);
        mockMvc.perform(get("/api/v1/cart").with(asCustomer(customer)))
                .andExpect(jsonPath("$.shops[0].shippingFee").value(40.0))
                .andExpect(jsonPath("$.shops[0].items[0].quantity").value(99))
                .andExpect(jsonPath("$.shops[0].items[0].lineTotal").value(9900.0))
                .andExpect(jsonPath("$.shops[0].items[0].available").value(7));

        mockMvc.perform(put("/api/v1/cart/items/{id}", shirt.variantId()).with(asCustomer(customer))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"quantity\":0}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(put("/api/v1/cart/items/{id}", UUID.randomUUID()).with(asCustomer(customer))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"quantity\":1}"))
                .andExpect(status().isNotFound());
        mockMvc.perform(post("/api/v1/cart/items").with(asCustomer(customer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"variantId\":\"%s\",\"quantity\":1}".formatted(UUID.randomUUID())))
                .andExpect(status().isNotFound());
    }

    @Test
    void multiShopCheckoutIsSplitPerShopAndPaid() throws Exception {
        UUID shopA = UUID.randomUUID();
        VariantSnapshot shirt = variant(shopA, "100.10", "40.00");
        VariantSnapshot hat = variant(shopA, "50.00", "40.00");
        VariantSnapshot mug = variant(UUID.randomUUID(), "20.05", "15.50");
        VariantSnapshot later = variant(shopA, "999.00", "40.00");
        addToCart(shirt, 2);
        addToCart(hat, 1);
        addToCart(mug, 3);
        addToCart(later, 1);

        // 200.20 + 50 + 60.15 goods, one shipping fee per shop: 40 + 15.50
        UUID checkout = placed(checkout("key-00001", "365.85", shirt, hat, mug)
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.status").value("PENDING_STOCK"))
                .andExpect(jsonPath("$.orders.length()").value(2))
                .andExpect(jsonPath("$.merchandiseTotal").value(310.35))
                .andExpect(jsonPath("$.shippingTotal").value(55.5)));

        // Later catalog changes must not alter what was agreed
        downstream.variants.remove(shirt.variantId());

        stockDecided(checkout, true);
        awaitStatus(checkout, "PENDING_PAYMENT");
        assertThat(cartVariantIds()).containsExactly(later.variantId());
        paymentDecided(checkout, true);
        awaitStatus(checkout, "PAID");

        mockMvc.perform(get("/api/v1/orders").with(asCustomer(customer)))
                .andExpect(jsonPath("$.totalItems").value(2))
                .andExpect(jsonPath("$.items[*].status").value(everyItem(is("PAID"))));
        mockMvc.perform(get("/api/v1/checkout/{id}", checkout).with(asCustomer("someone-else")))
                .andExpect(status().isNotFound());
        assertThat(publishedStatuses(checkout)).containsExactly("PENDING_STOCK", "PENDING_PAYMENT", "PAID");
    }

    @Test
    void sameIdempotencyKeyPlacesOneCheckoutEvenConcurrently() throws Exception {
        VariantSnapshot shirt = variant(UUID.randomUUID(), "10.00", "0.00");
        addToCart(shirt, 1);
        try (var executor = Executors.newFixedThreadPool(6)) {
            List<Callable<UUID>> requests = IntStream.range(0, 6).<Callable<UUID>>mapToObj(i ->
                    () -> placed(checkout("key-00001", "10.00", shirt).andExpect(status().isAccepted()))).toList();
            List<UUID> ids = executor.invokeAll(requests).stream().map(result -> result.resultNow()).toList();
            assertThat(ids.stream().distinct()).hasSize(1);
            assertThat(publishedStatuses(ids.getFirst())).containsExactly("PENDING_STOCK");

            // Still answered after the cart was emptied, but the key cannot be reused for something else
            stockDecided(ids.getFirst(), true);
            awaitStatus(ids.getFirst(), "PENDING_PAYMENT");
            assertThat(placed(checkout("key-00001", "10.00", shirt))).isEqualTo(ids.getFirst());
            checkout("key-00001", "11.00", shirt).andExpect(status().isConflict());
        }
    }

    @Test
    void refusesChangedPricesUnavailableItemsAndMissingKey() throws Exception {
        VariantSnapshot shirt = variant(UUID.randomUUID(), "10.00", "5.00");
        checkout("key-00001", "15.00", shirt).andExpect(status().isConflict()); // Not in the cart
        addToCart(shirt, 1);
        checkout("key-00001", "14.00", shirt).andExpect(status().isConflict());
        mockMvc.perform(post("/api/v1/checkout").with(asCustomer(customer))
                        .contentType(MediaType.APPLICATION_JSON).content(body("15.00", shirt)))
                .andExpect(status().isBadRequest());

        downstream.variants.put(shirt.variantId(), new VariantSnapshot(shirt.variantId(), shirt.productId(), "slug",
                "Shirt", "", "SKU", shirt.price(), shirt.shopId(), "Shop", shirt.shippingFee(), "seller", false));
        checkout("key-00001", "15.00", shirt).andExpect(status().isConflict());
        assertThat(jdbcClient.sql("SELECT count(*) FROM checkouts WHERE customer_keycloak_sub = :sub")
                .param("sub", customer).query(Long.class).single()).isZero();
    }

    @Test
    void outOfStockCancelsAndKeepsTheCart() throws Exception {
        VariantSnapshot shirt = variant(UUID.randomUUID(), "10.00", "0.00");
        addToCart(shirt, 1);
        UUID checkout = placed(checkout("key-00001", "10.00", shirt));
        stockDecided(checkout, false);
        awaitStatus(checkout, "CANCELLED");
        mockMvc.perform(get("/api/v1/checkout/{id}", checkout).with(asCustomer(customer)))
                .andExpect(jsonPath("$.cancelReason").value("OUT_OF_STOCK"));
        assertThat(cartVariantIds()).containsExactly(shirt.variantId());
    }

    @Test
    void failedPaymentCancelsAndRestoresTheCart() throws Exception {
        VariantSnapshot shirt = variant(UUID.randomUUID(), "10.00", "0.00");
        UUID checkout = awaitingPayment(shirt);
        assertThat(cartVariantIds()).isEmpty();
        paymentDecided(checkout, false);
        awaitStatus(checkout, "CANCELLED");
        assertThat(cartVariantIds()).containsExactly(shirt.variantId());
        assertThat(publishedStatuses(checkout)).containsExactly("PENDING_STOCK", "PENDING_PAYMENT", "CANCELLED");
    }

    @Test
    void expiredCheckoutIsCancelledOnceAndALatePaymentDoesNotReviveIt() throws Exception {
        VariantSnapshot shirt = variant(UUID.randomUUID(), "10.00", "0.00");
        UUID open = awaitingPayment(shirt);
        checkoutUseCase.cancelExpired();
        assertThat(checkoutStatus(open)).isEqualTo("PENDING_PAYMENT");

        jdbcClient.sql("UPDATE checkouts SET payment_expires_at = now() - interval '1 second' WHERE id = :id")
                .param("id", open).update();
        checkoutUseCase.cancelExpired();
        checkoutUseCase.cancelExpired();
        assertThat(checkoutStatus(open)).isEqualTo("CANCELLED");

        UUID latePayment = paymentDecided(open, true);
        await().atMost(TIMEOUT).until(() -> jdbcClient.sql("SELECT count(*) FROM processed_events WHERE event_id = :id")
                .param("id", latePayment).query(Long.class).single() == 1);
        assertThat(checkoutStatus(open)).isEqualTo("CANCELLED");
        assertThat(publishedStatuses(open)).containsExactly("PENDING_STOCK", "PENDING_PAYMENT", "CANCELLED");
    }

    @Test
    void answers503AndPlacesNothingWhileCatalogIsDown() throws Exception {
        VariantSnapshot shirt = variant(UUID.randomUUID(), "10.00", "0.00");
        addToCart(shirt, 1);
        downstream.catalogDown = true;
        try {
            mockMvc.perform(get("/api/v1/cart").with(asCustomer(customer)))
                    .andExpect(status().isServiceUnavailable());
            checkout("key-00001", "10.00", shirt).andExpect(status().isServiceUnavailable());
        } finally {
            downstream.catalogDown = false;
        }
        checkout("key-00001", "10.00", shirt).andExpect(status().isAccepted());
    }

    private UUID awaitingPayment(VariantSnapshot variant) throws Exception {
        addToCart(variant, 1);
        UUID checkout = placed(checkout("key-00001", variant.price().add(variant.shippingFee()).toString(), variant));
        stockDecided(checkout, true);
        awaitStatus(checkout, "PENDING_PAYMENT");
        return checkout;
    }

    private VariantSnapshot variant(UUID shopId, String price, String shippingFee) {
        UUID id = UUID.randomUUID();
        VariantSnapshot variant = new VariantSnapshot(id, UUID.randomUUID(), "slug-" + id, "Product", "Size: M", "SKU",
                new BigDecimal(price), shopId, "Shop " + shopId, new BigDecimal(shippingFee), "seller-" + shopId, true);
        downstream.variants.put(id, variant);
        return variant;
    }

    private void addToCart(VariantSnapshot variant, int quantity) throws Exception {
        mockMvc.perform(post("/api/v1/cart/items").with(asCustomer(customer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"variantId\":\"%s\",\"quantity\":%d}".formatted(variant.variantId(), quantity)))
                .andExpect(status().isNoContent());
    }

    private ResultActions checkout(String key, String expectedTotal, VariantSnapshot... variants) throws Exception {
        return mockMvc.perform(post("/api/v1/checkout").with(asCustomer(customer))
                .header(HttpHeaderNames.IDEMPOTENCY_KEY, key)
                .contentType(MediaType.APPLICATION_JSON).content(body(expectedTotal, variants)));
    }

    private static String body(String expectedTotal, VariantSnapshot... variants) {
        String ids = Arrays.stream(variants).map(variant -> "\"" + variant.variantId() + "\"")
                .collect(Collectors.joining(","));
        return """
                {"variantIds":[%s],"expectedTotal":%s,"recipientName":"Test","phone":"0812345678","address":"Bangkok"}
                """.formatted(ids, expectedTotal);
    }

    private UUID placed(ResultActions response) throws Exception {
        return UUID.fromString(jsonMapper.readTree(response.andReturn().getResponse().getContentAsByteArray())
                .path("id").asString());
    }

    private void stockDecided(UUID checkout, boolean reserved) {
        send(StockReservationDecidedEvent.TOPIC, checkout,
                new StockReservationDecidedEvent(checkout, reserved, Instant.now()));
    }

    private UUID paymentDecided(UUID checkout, boolean succeeded) {
        return send(PaymentDecidedEvent.TOPIC, checkout,
                new PaymentDecidedEvent(checkout, UUID.randomUUID(), succeeded, Instant.now()));
    }

    private UUID send(String topic, UUID key, Object payload) {
        UUID eventId = UUID.randomUUID();
        kafkaTemplate.send(topic, key.toString(), jsonMapper.writeValueAsString(
                new EventEnvelope<>(eventId, topic, 1, Instant.now(), null, payload))).join();
        return eventId;
    }

    private void awaitStatus(UUID checkout, String expected) {
        await().atMost(TIMEOUT).untilAsserted(() -> assertThat(checkoutStatus(checkout)).isEqualTo(expected));
    }

    private String checkoutStatus(UUID checkout) {
        return jdbcClient.sql("SELECT status FROM checkouts WHERE id = :id")
                .param("id", checkout).query(String.class).single();
    }

    private List<UUID> cartVariantIds() {
        return jdbcClient.sql("SELECT variant_id FROM cart_items WHERE customer_keycloak_sub = :sub")
                .param("sub", customer).query(UUID.class).list();
    }

    private List<String> publishedStatuses(UUID checkout) {
        return jdbcClient.sql("""
                        SELECT payload -> 'payload' ->> 'status' FROM outbox_events
                        WHERE aggregate_id = :id ORDER BY created_at
                        """)
                .param("id", checkout.toString()).query(String.class).list();
    }

    private static RequestPostProcessor asCustomer(String sub) {
        return jwt().authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER")).jwt(builder -> builder.subject(sub));
    }
}
