package com.apirat.shop.order;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.hamcrest.Matchers.closeTo;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.apirat.shop.contracts.events.EventEnvelope;
import com.apirat.shop.contracts.events.OrderCancelledEvent;
import com.apirat.shop.contracts.events.OrderCompletedEvent;
import com.apirat.shop.contracts.events.PaymentDecidedEvent;
import com.apirat.shop.contracts.events.RefundStatusChangedEvent;
import com.apirat.shop.contracts.events.StockReservationDecidedEvent;
import com.apirat.shop.contracts.events.UserBlockedEvent;
import com.apirat.shop.contracts.http.HttpHeaderNames;
import com.apirat.shop.order.OrderServiceTestConfiguration.FakeDownstream;
import com.apirat.shop.order.application.usecase.CheckoutUseCase;
import com.apirat.shop.order.application.usecase.OrderLifecycleUseCase;
import com.apirat.shop.order.domain.model.VariantSnapshot;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.apache.kafka.clients.producer.ProducerRecord;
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

// Traces are followed, but not sent anywhere
@SpringBootTest(properties = {
        "management.tracing.export.enabled=true", "management.tracing.export.otlp.enabled=false"})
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
    @Autowired
    private OrderLifecycleUseCase orderLifecycle;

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
                .andExpect(jsonPath("$.shops[0].mall").value(false))
                .andExpect(jsonPath("$.shops[0].items[0].quantity").value(99))
                .andExpect(jsonPath("$.shops[0].items[0].lineTotal").value(9900.0))
                .andExpect(jsonPath("$.shops[0].items[0].available").value(7))
                .andExpect(jsonPath("$.shops[0].items[0].imageUrl").value("/pictures/" + shirt.variantId()));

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
                .andExpect(jsonPath("$.items[*].status").value(everyItem(is("PAID"))))
                .andExpect(jsonPath("$.items[*].items[*].imageUrl").value(everyItem(startsWith("/pictures/"))));
        mockMvc.perform(get("/api/v1/checkout/{id}", checkout).with(asCustomer("someone-else")))
                .andExpect(status().isNotFound());
        assertThat(publishedStatuses(checkout)).containsExactly("PENDING_STOCK", "PENDING_PAYMENT", "PAID");
    }

    @Test
    void shippingIsFreeForAShopFromItsAmount() throws Exception {
        UUID shop = UUID.randomUUID();
        VariantSnapshot shirt = variant(shop, "80.00", "100.00", "40.00", "240.00");
        VariantSnapshot mug = variant(UUID.randomUUID(), "300.00", "15.00");
        addToCart(shirt, 2);
        addToCart(mug, 1);
        mockMvc.perform(get("/api/v1/cart").with(asCustomer(customer)))
                .andExpect(jsonPath("$.shops[?(@.shopId == '%s')].shippingFee".formatted(shop)).value(40.0))
                .andExpect(jsonPath("$.shops[?(@.shopId == '%s')].freeShippingFrom".formatted(shop)).value(240.0))
                .andExpect(jsonPath("$.shops[*].items[?(@.unitPrice == 80.0)].regularPrice").value(100.0));

        // 160 of this shop is not enough, however much is bought from another one
        checkout("key-00001", "475.00", shirt, mug).andExpect(status().isConflict());
        checkout("key-00001", "515.00", shirt, mug).andExpect(status().isAccepted());

        addToCart(shirt, 1);
        checkout("key-00002", "240.00", shirt)
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.shippingTotal").value(0.0))
                .andExpect(jsonPath("$.orders[0].shippingFee").value(0.0))
                .andExpect(jsonPath("$.orders[0].items[0].unitPrice").value(80.0));
    }

    @Test
    void customerReadsOneOrderAndAdminsFindTheOrdersOfEverybody() throws Exception {
        VariantSnapshot shirt = variant(UUID.randomUUID(), "100.00", "0.00");
        UUID order = paidOrder(shirt, "key-00001");
        String phone = "09" + "%08d".formatted(Math.floorMod(order.hashCode(), 100_000_000));
        jdbcClient.sql("UPDATE checkouts SET recipient_phone = :phone WHERE customer_keycloak_sub = :sub")
                .param("phone", phone).param("sub", customer).update();

        mockMvc.perform(get("/api/v1/orders/{id}", order).with(asCustomer(customer)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.order.id").value(order.toString()))
                .andExpect(jsonPath("$.shipTo.phone").value(phone));
        mockMvc.perform(get("/api/v1/orders/{id}", order).with(asCustomer("someone-else")))
                .andExpect(status().isNotFound());

        String number = order.toString().substring(0, 8).toUpperCase();
        for (String text : List.of(" " + number, phone)) {
            mockMvc.perform(get("/api/v1/admin/orders").param("q", text).with(asAdmin()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.items[*].order.id").value(contains(order.toString())))
                    .andExpect(jsonPath("$.items[0].shipTo.recipientName").value("Test"));
        }
        mockMvc.perform(get("/api/v1/admin/orders").param("q", phone).param("status", "SHIPPED").with(asAdmin()))
                .andExpect(jsonPath("$.totalItems").value(0));
        mockMvc.perform(get("/api/v1/admin/orders").param("q", phone.substring(0, 6)).with(asAdmin()))
                .andExpect(jsonPath("$.totalItems").value(0));
        mockMvc.perform(get("/api/v1/admin/orders").with(asAdmin()))
                .andExpect(jsonPath("$.items").isNotEmpty());
        for (RequestPostProcessor user : List.of(asCustomer(customer), asSeller("seller-" + shirt.shopId()))) {
            mockMvc.perform(get("/api/v1/admin/orders").with(user)).andExpect(status().isForbidden());
        }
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
        for (String phone : List.of("08123ABCDE", "081-234-5678", "081234567", "1812345678")) {
            mockMvc.perform(post("/api/v1/checkout").with(asCustomer(customer))
                            .header(HttpHeaderNames.IDEMPOTENCY_KEY, "key-00001")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body("15.00", shirt).replace("0812345678", phone)))
                    .andExpect(status().isBadRequest());
        }

        downstream.variants.put(shirt.variantId(), new VariantSnapshot(shirt.variantId(), shirt.productId(), "slug",
                "Shirt", "", "SKU", shirt.price(), null, shirt.shopId(), "Shop", shirt.shippingFee(), null, "seller",
                false, false, null));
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
    void checkoutWithoutAStockAnswerIsCancelledAndALateAnswerDoesNotReviveIt() throws Exception {
        VariantSnapshot shirt = variant(UUID.randomUUID(), "10.00", "0.00");
        addToCart(shirt, 1);
        UUID unanswered = placed(checkout("key-00001", "10.00", shirt));
        checkoutUseCase.cancelExpired();
        assertThat(checkoutStatus(unanswered)).isEqualTo("PENDING_STOCK");

        jdbcClient.sql("UPDATE checkouts SET created_at = now() - interval '5 minutes 1 second' WHERE id = :id")
                .param("id", unanswered).update();
        checkoutUseCase.cancelExpired();
        checkoutUseCase.cancelExpired();
        mockMvc.perform(get("/api/v1/checkout/{id}", unanswered).with(asCustomer(customer)))
                .andExpect(jsonPath("$.status").value("CANCELLED"))
                .andExpect(jsonPath("$.cancelReason").value("STOCK_TIMEOUT"));
        assertThat(cartVariantIds()).containsExactly(shirt.variantId());

        UUID lateAnswer = stockDecided(unanswered, true);
        await().atMost(TIMEOUT).until(() -> jdbcClient.sql("SELECT count(*) FROM processed_events WHERE event_id = :id")
                .param("id", lateAnswer).query(Long.class).single() == 1);
        assertThat(publishedStatuses(unanswered)).containsExactly("PENDING_STOCK", "CANCELLED");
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

    @Test
    void customerCancelsTheWholeCheckoutOnlyBeforePayment() throws Exception {
        VariantSnapshot shirt = variant(UUID.randomUUID(), "10.00", "0.00");
        addToCart(shirt, 1);
        UUID early = placed(checkout("key-00001", "10.00", shirt));
        cancelCheckout(early, "someone-else").andExpect(status().isNotFound());
        cancelCheckout(early, customer).andExpect(jsonPath("$.cancelReason").value("CUSTOMER_CANCELLED"));
        // The reservation that was already under way must not revive it
        stockDecided(early, true);

        UUID unpaid = placed(checkout("key-00002", "10.00", shirt));
        stockDecided(unpaid, true);
        awaitStatus(unpaid, "PENDING_PAYMENT");
        assertThat(cartVariantIds()).isEmpty();
        for (int request = 0; request < 2; request++) {
            cancelCheckout(unpaid, customer).andExpect(status().isOk());
        }
        assertThat(cartVariantIds()).containsExactly(shirt.variantId());
        assertThat(publishedStatuses(unpaid)).containsExactly("PENDING_STOCK", "PENDING_PAYMENT", "CANCELLED");

        UUID paid = placed(checkout("key-00003", "10.00", shirt));
        stockDecided(paid, true);
        awaitStatus(paid, "PENDING_PAYMENT");
        paymentDecided(paid, true);
        awaitStatus(paid, "PAID");
        cancelCheckout(paid, customer).andExpect(status().isConflict());
        assertThat(checkoutStatus(early)).isEqualTo("CANCELLED");
    }

    @Test
    void sellerShipsAndCustomerConfirms() throws Exception {
        VariantSnapshot shirt = variant(UUID.randomUUID(), "10.00", "5.00");
        String seller = shirt.sellerKeycloakSub();
        UUID unpaid = awaitingPayment(shirt);
        mockMvc.perform(get("/api/v1/seller/orders").with(asSeller(seller)))
                .andExpect(jsonPath("$.totalItems").value(0));
        orderAction("complete", orderId(unpaid), asCustomer(customer)).andExpect(status().isConflict());

        paymentDecided(unpaid, true);
        awaitStatus(unpaid, "PAID");
        UUID order = orderId(unpaid);
        mockMvc.perform(get("/api/v1/seller/orders").param("status", "PAID").with(asSeller(seller)))
                .andExpect(jsonPath("$.items[0].order.id").value(order.toString()))
                .andExpect(jsonPath("$.items[0].shipTo.address").value("Bangkok"))
                .andExpect(jsonPath("$.items[0].deadline").isNotEmpty());
        mockMvc.perform(get("/api/v1/seller/orders").with(asSeller("another-seller")))
                .andExpect(jsonPath("$.totalItems").value(0));
        mockMvc.perform(get("/api/v1/seller/orders").with(asCustomer(customer))).andExpect(status().isForbidden());

        orderAction("complete", order, asCustomer(customer)).andExpect(status().isConflict());
        sellerShips(order, "another-seller").andExpect(status().isNotFound());
        for (int request = 0; request < 2; request++) {
            sellerShips(order, seller).andExpect(jsonPath("$.order.status").value("SHIPPED"));
        }
        orderAction("cancel", order, asCustomer(customer)).andExpect(status().isConflict());
        orderAction("complete", order, asCustomer("someone-else")).andExpect(status().isNotFound());
        expectPendingEarnings(seller, 14.5, 0.5);
        expectPendingEarnings("another-seller", 0, 0);
        for (int request = 0; request < 2; request++) {
            orderAction("complete", order, asCustomer(customer))
                    .andExpect(jsonPath("$.status").value("COMPLETED"));
        }
        assertThat(completedEvents(order)).containsExactly(seller + " 14.50 0.50");
        expectPendingEarnings(seller, 0, 0);
        sellerShips(order, seller).andExpect(status().isConflict());
        mockMvc.perform(get("/api/v1/seller/orders").with(asSeller(seller)))
                .andExpect(jsonPath("$.items[0].shipTo").isEmpty());
    }

    @Test
    void cancellingOnePaidOrderRefundsOnlyThatOrder() throws Exception {
        VariantSnapshot shirt = variant(UUID.randomUUID(), "10.00", "5.00");
        VariantSnapshot mug = variant(UUID.randomUUID(), "20.00", "0.00");
        addToCart(shirt, 2);
        addToCart(mug, 1);
        UUID checkout = placed(checkout("key-00001", "45.00", shirt, mug));
        stockDecided(checkout, true);
        awaitStatus(checkout, "PENDING_PAYMENT");
        paymentDecided(checkout, true);
        awaitStatus(checkout, "PAID");
        UUID shirtOrder = orderOf(checkout, shirt);

        mockMvc.perform(post("/api/v1/orders/{id}/cancel", shirtOrder).with(asCustomer(customer))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"simulatedRefundOutcome\":\"FAILURE\",\"refundToWallet\":true}"))
                .andExpect(jsonPath("$.status").value("CANCELLED"))
                .andExpect(jsonPath("$.cancelReason").value("CUSTOMER_CANCELLED"))
                .andExpect(jsonPath("$.refundStatus").value("PENDING"));
        orderAction("cancel", shirtOrder, asCustomer(customer)).andExpect(status().isOk());
        assertThat(jdbcClient.sql("""
                        SELECT (payload -> 'payload' ->> 'refundAmount') || ' '
                            || (payload -> 'payload' -> 'items' -> 0 ->> 'quantity') || ' '
                            || (payload -> 'payload' ->> 'simulatedRefundOutcome') || ' '
                            || (payload -> 'payload' ->> 'refundToWallet')
                        FROM outbox_events WHERE aggregate_id = :id
                        """).param("id", shirtOrder.toString()).query(String.class).list())
                .containsExactly("25.00 2 FAILURE true");
        assertThat(orderStatus(orderOf(checkout, mug))).isEqualTo("PAID");

        refundChanged(shirtOrder, RefundStatusChangedEvent.Status.FAILED);
        awaitRefund(shirtOrder, "FAILED");
        refundChanged(shirtOrder, RefundStatusChangedEvent.Status.SUCCEEDED);
        awaitRefund(shirtOrder, "SUCCEEDED");
    }

    @Test
    void overdueOrdersAreCancelledOrCompletedByTheClock() throws Exception {
        VariantSnapshot shirt = variant(UUID.randomUUID(), "10.00", "0.00");
        UUID unshipped = paidOrder(shirt, "key-00001");
        UUID shipped = paidOrder(shirt, "key-00002");
        UUID recent = paidOrder(shirt, "key-00003");
        sellerShips(shipped, shirt.sellerKeycloakSub()).andExpect(status().isOk());

        moveBack(recent, "6 days 23 hours");
        moveBack(unshipped, "7 days 1 second");
        moveBack(shipped, "7 days 1 second");
        for (int run = 0; run < 2; run++) {
            orderLifecycle.cancelUnshipped();
            orderLifecycle.completeUnconfirmed();
        }
        assertThat(orderStatus(recent)).isEqualTo("PAID");
        assertThat(orderStatus(shipped)).isEqualTo("COMPLETED");
        assertThat(orderStatus(unshipped)).isEqualTo("CANCELLED");
        assertThat(jdbcClient.sql("SELECT count(*) FROM outbox_events WHERE aggregate_id = :id")
                .param("id", unshipped.toString()).query(Long.class).single()).isEqualTo(1);
        mockMvc.perform(get("/api/v1/orders").with(asCustomer(customer)))
                .andExpect(jsonPath("$.items[?(@.id == '" + unshipped + "')].cancelReason").value("NOT_SHIPPED"));
    }

    @Test
    void blockingASellerCancelsWhatIsNotShippedYet() throws Exception {
        UUID blockedShop = UUID.randomUUID();
        VariantSnapshot blocked = variant(blockedShop, "100.00", "0.00");
        VariantSnapshot other = variant(UUID.randomUUID(), "50.00", "0.00");
        String seller = "seller-" + blockedShop;
        UUID shipped = paidOrder(blocked, "key-00004");
        sellerShips(shipped, seller).andExpect(status().isOk());
        UUID paid = paidOrder(blocked, "key-00002");
        UUID paidElsewhere = paidOrder(other, "key-00003");
        UUID unpaid = awaitingPayment(blocked);

        Instant now = Instant.now();
        send(UserBlockedEvent.TOPIC, UUID.randomUUID(), new UserBlockedEvent(UUID.randomUUID(), seller, true, now));
        await().atMost(TIMEOUT).until(() -> orderStatus(paid).equals("CANCELLED"));
        awaitStatus(unpaid, "CANCELLED");
        assertThat(jdbcClient.sql("SELECT DISTINCT cancel_reason FROM orders WHERE id = :paid OR checkout_id = :unpaid")
                .param("paid", paid).param("unpaid", unpaid).query(String.class).list())
                .containsExactly("SELLER_BLOCKED");
        assertThat(cartVariantIds()).contains(blocked.variantId());
        assertThat(orderStatus(shipped)).isEqualTo("SHIPPED");
        assertThat(orderStatus(paidElsewhere)).isEqualTo("PAID");
        expectRefundRequested(paid);

        // Unblocking stops it; an older block that arrives late changes nothing
        send(UserBlockedEvent.TOPIC, UUID.randomUUID(),
                new UserBlockedEvent(UUID.randomUUID(), seller, false, now.plusSeconds(1)));
        await().atMost(TIMEOUT).until(() -> !isBlocked(seller));
        orderLifecycle.onUserBlocked(UUID.randomUUID(), new UserBlockedEvent(UUID.randomUUID(), seller, true, now));
        assertThat(isBlocked(seller)).isFalse();
    }

    private boolean isBlocked(String seller) {
        return jdbcClient.sql("SELECT blocked FROM user_block_states WHERE keycloak_sub = :sub")
                .param("sub", seller).query(Boolean.class).single();
    }

    private void expectRefundRequested(UUID order) {
        assertThat(jdbcClient.sql("""
                        SELECT count(*) FROM outbox_events
                        WHERE event_type = :type AND aggregate_id = :id
                        """).param("type", OrderCancelledEvent.TOPIC).param("id", order.toString()).query(Long.class).single()).isEqualTo(1);
    }

    /** What a consumer publishes belongs to the trace of the event it received. */
    @Test
    void consumersContinueTheTraceOfAnEvent() throws Exception {
        VariantSnapshot shirt = variant(UUID.randomUUID(), "100.00", "0.00");
        addToCart(shirt, 1);
        UUID checkout = placed(checkout("key-00001", "100.00", shirt));
        String trace = UUID.randomUUID().toString().replace("-", "");
        var event = new StockReservationDecidedEvent(checkout, true, Instant.now());
        var message = new ProducerRecord<String, String>(StockReservationDecidedEvent.TOPIC, jsonMapper.writeValueAsString(
                new EventEnvelope<>(UUID.randomUUID(), StockReservationDecidedEvent.TOPIC, 1, Instant.now(), "req-trace",
                        event)));
        message.headers().add("traceparent", ("00-" + trace + "-00f067aa0ba902b7-01").getBytes(StandardCharsets.UTF_8));
        // Not the template of the application: it would replace the trace with its own
        try (var producer = kafkaTemplate.getProducerFactory().createNonTransactionalProducer()) {
            producer.send(message).get();
        }
        awaitStatus(checkout, "PENDING_PAYMENT");
        assertThat(jdbcClient.sql("""
                        SELECT trace_parent FROM outbox_events
                        WHERE aggregate_id = :id ORDER BY created_at DESC LIMIT 1
                        """).param("id", checkout.toString()).query(String.class).single())
                .startsWith("00-" + trace + "-");
    }

    @Test
    void ordersAreFoundByNumberAndState() throws Exception {
        UUID shopId = UUID.randomUUID();
        VariantSnapshot shirt = variant(shopId, "100.00", "0.00");
        UUID paid = paidOrder(shirt, "key-00001");
        UUID shipped = paidOrder(shirt, "key-00002");
        sellerShips(shipped, "seller-" + shopId).andExpect(status().isOk());
        String number = paid.toString().substring(0, 8).toUpperCase();

        for (var list : List.of(
                Map.entry("/api/v1/orders", "$.items[*].id"),
                Map.entry("/api/v1/seller/orders", "$.items[*].order.id"))) {
            RequestPostProcessor user = list.getKey().contains("seller")
                    ? asSeller("seller-" + shopId) : asCustomer(customer);
            mockMvc.perform(get(list.getKey()).param("number", " " + number + " ").with(user))
                    .andExpect(jsonPath(list.getValue()).value(contains(paid.toString())));
            mockMvc.perform(get(list.getKey()).param("status", "SHIPPED", "COMPLETED").with(user))
                    .andExpect(jsonPath(list.getValue()).value(contains(shipped.toString())));
            mockMvc.perform(get(list.getKey()).param("status", "SHIPPED").param("number", number).with(user))
                    .andExpect(jsonPath("$.totalItems").value(0));
            mockMvc.perform(get(list.getKey()).param("number", "%").with(user))
                    .andExpect(jsonPath("$.totalItems").value(0));
            mockMvc.perform(get(list.getKey()).with(user)).andExpect(jsonPath("$.totalItems").value(2));
        }
        mockMvc.perform(get("/api/v1/orders").param("number", number).with(asCustomer("someone-else")))
                .andExpect(jsonPath("$.totalItems").value(0));
    }

    @Test
    void shippingAndCancellingAtTheSameTimeHasOneWinner() throws Exception {
        VariantSnapshot shirt = variant(UUID.randomUUID(), "10.00", "0.00");
        try (var executor = Executors.newFixedThreadPool(2)) {
            for (int round = 0; round < 5; round++) {
                UUID order = paidOrder(shirt, "key-0000" + round);
                List<Callable<Integer>> race = List.of(
                        () -> sellerShips(order, shirt.sellerKeycloakSub()).andReturn().getResponse().getStatus(),
                        () -> orderAction("cancel", order, asCustomer(customer))
                                .andReturn().getResponse().getStatus());
                assertThat(executor.invokeAll(race).stream().map(result -> result.resultNow()).toList())
                        .containsExactlyInAnyOrder(200, 409);
            }
        }
    }

    private void expectPendingEarnings(String seller, double amount, double commission) throws Exception {
        mockMvc.perform(get("/api/v1/seller/orders/pending-earnings").with(asSeller(seller)))
                .andExpect(jsonPath("$.sellerAmount", closeTo(amount, 0.001), Double.class))
                .andExpect(jsonPath("$.commission", closeTo(commission, 0.001), Double.class));
    }

    private List<String> completedEvents(UUID order) {
        return jdbcClient.sql("""
                        SELECT (payload -> 'payload' ->> 'sellerKeycloakSub') || ' '
                            || (payload -> 'payload' ->> 'sellerAmount') || ' '
                            || (payload -> 'payload' ->> 'commission')
                        FROM outbox_events WHERE aggregate_id = :id AND event_type = :topic
                        """)
                .param("id", order.toString()).param("topic", OrderCompletedEvent.TOPIC).query(String.class).list();
    }

    private UUID paidOrder(VariantSnapshot variant, String key) throws Exception {
        addToCart(variant, 1);
        UUID checkout = placed(checkout(key, variant.price().add(variant.shippingFee()).toString(), variant));
        stockDecided(checkout, true);
        awaitStatus(checkout, "PENDING_PAYMENT");
        paymentDecided(checkout, true);
        awaitStatus(checkout, "PAID");
        return orderId(checkout);
    }

    private ResultActions cancelCheckout(UUID checkout, String sub) throws Exception {
        return mockMvc.perform(post("/api/v1/checkout/{id}/cancel", checkout).with(asCustomer(sub)));
    }

    private ResultActions orderAction(String action, UUID order, RequestPostProcessor user) throws Exception {
        return mockMvc.perform(post("/api/v1/orders/{id}/" + action, order).with(user));
    }

    private ResultActions sellerShips(UUID order, String seller) throws Exception {
        return mockMvc.perform(post("/api/v1/seller/orders/{id}/ship", order).with(asSeller(seller)));
    }

    private UUID orderId(UUID checkout) {
        return jdbcClient.sql("SELECT id FROM orders WHERE checkout_id = :id")
                .param("id", checkout).query(UUID.class).single();
    }

    private UUID orderOf(UUID checkout, VariantSnapshot variant) {
        return jdbcClient.sql("SELECT id FROM orders WHERE checkout_id = :id AND shop_id = :shop")
                .param("id", checkout).param("shop", variant.shopId()).query(UUID.class).single();
    }

    private String orderStatus(UUID order) {
        return jdbcClient.sql("SELECT status FROM orders WHERE id = :id")
                .param("id", order).query(String.class).single();
    }

    private void moveBack(UUID order, String age) {
        jdbcClient.sql("UPDATE orders SET status_changed_at = now() - CAST(:age AS INTERVAL) WHERE id = :id")
                .param("age", age).param("id", order).update();
    }

    private void refundChanged(UUID order, RefundStatusChangedEvent.Status status) {
        send(RefundStatusChangedEvent.TOPIC, order,
                new RefundStatusChangedEvent(order, UUID.randomUUID(), status, Instant.now()));
    }

    private void awaitRefund(UUID order, String expected) {
        await().atMost(TIMEOUT).untilAsserted(() -> assertThat(
                jdbcClient.sql("SELECT refund_status FROM orders WHERE id = :id")
                        .param("id", order).query(String.class).single()).isEqualTo(expected));
    }

    private UUID awaitingPayment(VariantSnapshot variant) throws Exception {
        addToCart(variant, 1);
        UUID checkout = placed(checkout("key-00001", variant.price().add(variant.shippingFee()).toString(), variant));
        stockDecided(checkout, true);
        awaitStatus(checkout, "PENDING_PAYMENT");
        return checkout;
    }

    private VariantSnapshot variant(UUID shopId, String price, String shippingFee) {
        return variant(shopId, price, null, shippingFee, null);
    }

    private VariantSnapshot variant(
            UUID shopId, String price, String regularPrice, String shippingFee, String freeShippingFrom) {
        UUID id = UUID.randomUUID();
        VariantSnapshot variant = new VariantSnapshot(id, UUID.randomUUID(), "slug-" + id, "Product", "Size: M", "SKU",
                new BigDecimal(price), decimal(regularPrice), shopId, "Shop " + shopId, new BigDecimal(shippingFee),
                decimal(freeShippingFrom), "seller-" + shopId, true, false, "/pictures/" + id);
        downstream.variants.put(id, variant);
        return variant;
    }

    private static BigDecimal decimal(String number) {
        return number == null ? null : new BigDecimal(number);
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

    private UUID stockDecided(UUID checkout, boolean reserved) {
        return send(StockReservationDecidedEvent.TOPIC, checkout,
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

    private static RequestPostProcessor asSeller(String sub) {
        return jwt().authorities(new SimpleGrantedAuthority("ROLE_SELLER")).jwt(builder -> builder.subject(sub));
    }

    private static RequestPostProcessor asAdmin() {
        return jwt().authorities(new SimpleGrantedAuthority("ROLE_ADMIN"));
    }

    private static RequestPostProcessor asCustomer(String sub) {
        return jwt().authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER")).jwt(builder -> builder.subject(sub));
    }
}
