package com.apirat.shop.order;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.hamcrest.Matchers.closeTo;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.nullValue;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.apirat.shop.contracts.ContractSamples;
import com.apirat.shop.contracts.events.AccountDeletedEvent;
import com.apirat.shop.contracts.events.CashCollectedEvent;
import com.apirat.shop.contracts.events.EventEnvelope;
import com.apirat.shop.contracts.events.ExchangeChangedEvent;
import com.apirat.shop.contracts.events.ExchangeStockDecidedEvent;
import com.apirat.shop.contracts.events.OrderBooksEvent;
import com.apirat.shop.contracts.events.OrderCancelledEvent;
import com.apirat.shop.contracts.events.OrderChangedEvent;
import com.apirat.shop.contracts.events.OrderCompletedEvent;
import com.apirat.shop.contracts.events.OrderReturnedEvent;
import com.apirat.shop.contracts.events.PaymentDecidedEvent;
import com.apirat.shop.contracts.events.RefundStatusChangedEvent;
import com.apirat.shop.contracts.events.ReturnRestockedEvent;
import com.apirat.shop.contracts.events.StockReservationDecidedEvent;
import com.apirat.shop.contracts.events.UserBlockedEvent;
import com.apirat.shop.contracts.http.HttpHeaderNames;
import com.apirat.shop.order.OrderServiceTestConfiguration.FakeDownstream;
import com.apirat.shop.order.application.usecase.CheckoutUseCase;
import com.apirat.shop.order.application.usecase.ExchangeOrderUseCase;
import com.apirat.shop.order.application.usecase.MoveParcelsUseCase;
import com.apirat.shop.order.application.usecase.OrderLifecycleUseCase;
import com.apirat.shop.order.application.usecase.ReturnOrderUseCase;
import com.apirat.shop.order.application.usecase.SendBooksUseCase;
import com.apirat.shop.order.domain.model.Carrier;
import com.apirat.shop.order.domain.model.SaleLimit;
import com.apirat.shop.order.domain.model.ShippingOption;
import com.apirat.shop.order.domain.model.VariantSnapshot;
import com.jayway.jsonpath.JsonPath;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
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
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import tools.jackson.databind.json.JsonMapper;

// Traces are followed, but not sent anywhere
@SpringBootTest(properties = {"management.tracing.export.enabled=true", "management.tracing.export.otlp.enabled=false"})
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

    @Autowired
    private ReturnOrderUseCase returnOrders;

    @Autowired
    private ExchangeOrderUseCase exchangeOrders;

    @Autowired
    private MoveParcelsUseCase parcels;

    @Autowired
    private SendBooksUseCase sendBooks;

    @Autowired
    private MeterRegistry meterRegistry;

    private final String customer = "customer-" + UUID.randomUUID();

    @Test
    void cartRequiresCustomerRoleAndShowsCurrentPriceAndStock() throws Exception {
        mockMvc.perform(get("/api/v1/cart"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().exists(HttpHeaderNames.X_REQUEST_ID));
        mockMvc.perform(get("/api/v1/cart").with(asCustomer(customer)))
                .andExpect(jsonPath("$.shops").isEmpty());

        VariantSnapshot shirt = variant(UUID.randomUUID(), "100.00", "40.00");
        addToCart(shirt, 60);
        addToCart(shirt, 60); // Capped, not rejected
        downstream.stock.put(shirt.variantId(), 7);
        mockMvc.perform(get("/api/v1/cart").with(asCustomer(customer)))
                .andExpect(jsonPath("$.shops[0].mall").value(false))
                .andExpect(jsonPath("$.shops[0].items[0].quantity").value(99))
                .andExpect(jsonPath("$.shops[0].items[0].lineTotal").value(9900.0))
                .andExpect(jsonPath("$.shops[0].items[0].available").value(7))
                .andExpect(jsonPath("$.shops[0].items[0].imageUrl").value("/pictures/" + shirt.variantId()));

        mockMvc.perform(put("/api/v1/cart/items/{id}", shirt.variantId())
                        .with(asCustomer(customer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"quantity\":0}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(put("/api/v1/cart/items/{id}", UUID.randomUUID())
                        .with(asCustomer(customer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"quantity\":1}"))
                .andExpect(status().isNotFound());
        mockMvc.perform(post("/api/v1/cart/items")
                        .with(asCustomer(customer))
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

        long measured = checkoutsMeasured("PENDING_PAYMENT");
        stockDecided(checkout, true);
        awaitStatus(checkout, "PENDING_PAYMENT");
        assertThat(checkoutsMeasured("PENDING_PAYMENT")).isGreaterThan(measured);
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

    private long checkoutsMeasured(String status) {
        return meterRegistry.find("apirat.checkout").tag("status", status).timers().stream()
                .mapToLong(Timer::count)
                .sum();
    }

    @Test
    void shippingIsFreeForAShopFromItsAmount() throws Exception {
        UUID shop = UUID.randomUUID();
        VariantSnapshot shirt = variant(shop, "80.00", "100.00", "40.00", "240.00");
        VariantSnapshot mug = variant(UUID.randomUUID(), "300.00", "15.00");
        addToCart(shirt, 2);
        addToCart(mug, 1);
        mockMvc.perform(get("/api/v1/cart").with(asCustomer(customer)))
                .andExpect(jsonPath("$.shops[?(@.shopId == '%s')].freeShippingFrom".formatted(shop))
                        .value(240.0))
                .andExpect(jsonPath("$.shops[*].items[?(@.unitPrice == 80.0)].regularPrice")
                        .value(100.0));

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
    void aLimitedSaleIsNeverOversold() throws Exception {
        SaleLimit limit = new SaleLimit(Instant.now().truncatedTo(ChronoUnit.MICROS), 5, 2);
        VariantSnapshot shirt = limited(limit);
        List<String> customers =
                IntStream.range(0, 12).mapToObj(i -> customer + "-" + i).toList();
        for (String sub : customers) {
            putIntoCart(sub, shirt, 1);
        }
        try (var executor = Executors.newFixedThreadPool(12)) {
            List<Integer> statuses = executor
                    .invokeAll(customers.stream()
                            .<Callable<Integer>>map(sub -> () -> buy(sub, shirt, "10.00")
                                    .andReturn()
                                    .getResponse()
                                    .getStatus())
                            .toList())
                    .stream()
                    .map(Future::resultNow)
                    .toList();
            assertThat(statuses).containsOnly(202, 409);
            assertThat(statuses.stream().filter(status -> status == 202)).hasSize(5);
        }
        assertThat(claimed(shirt)).isEqualTo(5);
        buy(customers.getLast(), shirt, "10.00"); // Whoever it was, nothing is left
        assertThat(claimed(shirt)).isEqualTo(5);

        String winner = jdbcClient
                .sql("""
                        SELECT o.customer_keycloak_sub FROM sale_claims c JOIN orders o ON o.id = c.order_id
                        WHERE c.product_id = :id LIMIT 1
                        """)
                .param("id", shirt.productId())
                .query(String.class)
                .single();
        UUID checkout = jdbcClient
                .sql("SELECT id FROM checkouts WHERE customer_keycloak_sub = :sub")
                .param("sub", winner)
                .query(UUID.class)
                .single();
        for (int request = 0; request < 2; request++) {
            cancelCheckout(checkout, winner).andExpect(status().isOk());
        }
        assertThat(claimed(shirt)).isEqualTo(4);
        assertThat(jdbcClient
                        .sql("""
                        SELECT concat(payload #>> '{payload,claimed}', ' ', payload #>> '{payload,revision}')
                        FROM outbox_events WHERE aggregate_id = :id
                        """)
                        .param("id", shirt.productId().toString())
                        .query(String.class)
                        .list())
                .containsExactlyInAnyOrder("1 1", "2 2", "3 3", "4 4", "5 5", "4 6");
    }

    @Test
    void oneCustomerGetsOnlySoManyUnitsOfASale() throws Exception {
        VariantSnapshot shirt = limited(new SaleLimit(Instant.now().truncatedTo(ChronoUnit.MICROS), null, 2));
        putIntoCart(customer, shirt, 3);
        buy(customer, shirt, "30.00")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.type").value(containsString("sale-customer-limit")));
        putIntoCart("another-" + customer, shirt, 2);
        buy("another-" + customer, shirt, "20.00").andExpect(status().isAccepted());
        assertThat(claimed(shirt)).isEqualTo(2);
    }

    @Test
    void nobodyOrdersFromAShopThatIsClosed() throws Exception {
        VariantSnapshot shirt = variant(UUID.randomUUID(), "10.00", "0.00");
        VariantSnapshot closed = new VariantSnapshot(
                shirt.variantId(),
                shirt.productId(),
                "slug",
                "Shirt",
                "",
                "SKU",
                shirt.price(),
                null,
                shirt.shopId(),
                "Shop",
                500,
                shirt.shippingOptions(),
                null,
                shirt.sellerKeycloakSub(),
                true,
                false,
                null,
                null,
                LocalDate.of(2099, 1, 5),
                null);
        downstream.variants.put(closed.variantId(), closed);
        // It can wait in the cart
        putIntoCart(customer, closed, 1);
        mockMvc.perform(get("/api/v1/cart").with(asCustomer(customer)))
                .andExpect(jsonPath("$.shops[0].opensOn").value("2099-01-05"))
                .andExpect(jsonPath("$.shops[0].items[0].sellable").value(true));
        buy(customer, closed, "10.00")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.type").value(containsString("shop-on-holiday")));

        downstream.variants.put(shirt.variantId(), shirt);
        buy(customer, shirt, "10.00").andExpect(status().isAccepted());
    }

    private VariantSnapshot limited(SaleLimit limit) {
        VariantSnapshot shirt = variant(UUID.randomUUID(), "10.00", "0.00");
        VariantSnapshot limited = new VariantSnapshot(
                shirt.variantId(),
                shirt.productId(),
                "slug",
                "Shirt",
                "",
                "SKU",
                shirt.price(),
                new BigDecimal("20.00"),
                shirt.shopId(),
                "Shop",
                500,
                shirt.shippingOptions(),
                null,
                shirt.sellerKeycloakSub(),
                true,
                false,
                null,
                limit,
                null,
                null);
        downstream.variants.put(limited.variantId(), limited);
        return limited;
    }

    @Test
    void anItemSavedForLaterKeepsItsQuantityAndIsNotOrdered() throws Exception {
        VariantSnapshot shirt = variant(UUID.randomUUID(), "100.00", "40.00");
        VariantSnapshot hat = variant(UUID.randomUUID(), "50.00", "0.00");
        moveInCart("items", shirt, "save").andExpect(status().isNotFound());
        addToCart(shirt, 3);
        addToCart(hat, 1);
        moveInCart("items", shirt, "save").andExpect(status().isNoContent());
        assertThat(cartVariantIds()).containsExactly(hat.variantId());
        downstream.stock.put(shirt.variantId(), 2);
        mockMvc.perform(get("/api/v1/cart/saved").with(asCustomer(customer)))
                .andExpect(jsonPath("$.shops.length()").value(1))
                .andExpect(jsonPath("$.shops[0].items[0].quantity").value(3))
                .andExpect(jsonPath("$.shops[0].items[0].available").value(2));
        mockMvc.perform(get("/api/v1/cart/saved").with(asCustomer("somebody-else")))
                .andExpect(jsonPath("$.shops").isEmpty());

        // Put into the cart again meanwhile: nothing gets lost
        addToCart(shirt, 98);
        moveInCart("saved", shirt, "put-back").andExpect(status().isNoContent());
        moveInCart("saved", shirt, "put-back").andExpect(status().isNotFound());
        assertThat(cartVariantIds()).containsExactlyInAnyOrder(hat.variantId(), shirt.variantId());
        assertThat(jdbcClient
                        .sql("SELECT quantity FROM cart_items WHERE variant_id = :id")
                        .param("id", shirt.variantId())
                        .query(Integer.class)
                        .single())
                .isEqualTo(99);

        moveInCart("items", shirt, "save").andExpect(status().isNoContent());
        mockMvc.perform(delete("/api/v1/cart/saved/{id}", shirt.variantId()).with(asCustomer(customer)))
                .andExpect(status().isNoContent());
        moveInCart("saved", shirt, "put-back").andExpect(status().isNotFound());
    }

    @Test
    void aFullCartTakesNothingBack() throws Exception {
        VariantSnapshot shirt = variant(UUID.randomUUID(), "100.00", "40.00");
        addToCart(shirt, 1);
        moveInCart("items", shirt, "save").andExpect(status().isNoContent());
        fill("cart_items");
        moveInCart("saved", shirt, "put-back")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.type").value(containsString("cart-full")));
        fill("saved_items");
        UUID other = jdbcClient
                .sql("SELECT variant_id FROM cart_items WHERE customer_keycloak_sub = :sub LIMIT 1")
                .param("sub", customer)
                .query(UUID.class)
                .single();
        mockMvc.perform(post("/api/v1/cart/items/{id}/save", other).with(asCustomer(customer)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.type").value(containsString("saved-full")));
    }

    private void fill(String table) {
        jdbcClient.sql("""
                        INSERT INTO %s (customer_keycloak_sub, variant_id, quantity, added_at)
                        SELECT :sub, gen_random_uuid(), 1, now() FROM generate_series(1, 50)
                        """.formatted(table)).param("sub", customer).update();
    }

    private ResultActions moveInCart(String from, VariantSnapshot variant, String action) throws Exception {
        return mockMvc.perform(post("/api/v1/cart/" + from + "/{id}/" + action, variant.variantId())
                .with(asCustomer(customer)));
    }

    private void putIntoCart(String sub, VariantSnapshot variant, int quantity) throws Exception {
        mockMvc.perform(post("/api/v1/cart/items")
                        .with(asCustomer(sub))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"variantId\":\"%s\",\"quantity\":%d}".formatted(variant.variantId(), quantity)))
                .andExpect(status().isNoContent());
    }

    private ResultActions buy(String sub, VariantSnapshot variant, String total) throws Exception {
        return mockMvc.perform(post("/api/v1/checkout")
                .with(asCustomer(sub))
                .header(HttpHeaderNames.IDEMPOTENCY_KEY, "key-" + UUID.randomUUID())
                .contentType(MediaType.APPLICATION_JSON)
                .content(body(total, variant)));
    }

    private int claimed(VariantSnapshot variant) {
        return jdbcClient
                .sql("SELECT claimed FROM sale_quotas WHERE product_id = :id")
                .param("id", variant.productId())
                .query(Integer.class)
                .single();
    }

    @Test
    void customerPaysForTheDistanceTheWeightAndTheCarrierTheyChose() throws Exception {
        VariantSnapshot rice = variant(UUID.randomUUID(), "100.00", "0.00");
        ShippingOption post = new ShippingOption(
                Carrier.THAILAND_POST,
                new BigDecimal("40"),
                BigDecimal.TEN,
                new BigDecimal("50"),
                new BigDecimal("15"));
        ShippingOption kex = new ShippingOption(
                Carrier.KEX, new BigDecimal("60"), BigDecimal.TEN, new BigDecimal("50"), new BigDecimal("15"));
        VariantSnapshot heavy = new VariantSnapshot(
                rice.variantId(),
                rice.productId(),
                "slug",
                "Rice",
                "",
                "SKU",
                rice.price(),
                null,
                rice.shopId(),
                "Shop",
                2500,
                List.of(post, kex),
                null,
                rice.sellerKeycloakSub(),
                true,
                false,
                null,
                null,
                null,
                null);
        downstream.variants.put(heavy.variantId(), heavy);
        addToCart(heavy, 1);
        mockMvc.perform(post("/api/v1/checkout/preview")
                        .with(asCustomer(customer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"variantIds\":[\"%s\"],\"postalCode\":\"50200\"}".formatted(heavy.variantId())))
                .andExpect(jsonPath("$.shops[0].weightGrams").value(2500))
                .andExpect(jsonPath("$.shops[0].carrier").value("THAILAND_POST"))
                .andExpect(jsonPath("$.shippingTotal").value(80.0))
                .andExpect(jsonPath("$.shops[0].carriers[1].fee").value(100.0));

        String request = body("190", heavy).replace("}", ",\"carriers\":{\"%s\":\"%s\"}}");
        checkoutBody("key-00001", request.formatted(heavy.shopId(), "SPX"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.type").value(containsString("carrier-unavailable")));
        UUID checkout = placed(checkoutBody("key-00001", request.formatted(heavy.shopId(), "KEX"))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.address").value("Bangkok 10110"))
                .andExpect(jsonPath("$.orders[0].delivery.carrier").value("KEX"))
                .andExpect(jsonPath("$.orders[0].delivery.weightGrams").value(2500)));
        jdbcClient
                .sql("UPDATE orders SET status = 'PAID' WHERE checkout_id = :id")
                .param("id", checkout)
                .update();
        UUID order = jdbcClient
                .sql("SELECT id FROM orders WHERE checkout_id = :id")
                .param("id", checkout)
                .query(UUID.class)
                .single();
        String parcel = "{\"carrier\":\"%s\",\"trackingNumber\":\"TH000111\"}";
        shipment(post("/api/v1/seller/orders/{id}/ship", order), heavy.sellerKeycloakSub(), parcel.formatted("SPX"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.type").value(containsString("carrier-differs")));
        shipment(post("/api/v1/seller/orders/{id}/ship", order), heavy.sellerKeycloakSub(), parcel.formatted("KEX"))
                .andExpect(status().isOk());
    }

    @Test
    void customerReadsOneOrderAndAdminsFindTheOrdersOfEverybody() throws Exception {
        VariantSnapshot shirt = variant(UUID.randomUUID(), "100.00", "0.00");
        UUID order = paidOrder(shirt, "key-00001");
        String phone = "09" + "%08d".formatted(Math.floorMod(order.hashCode(), 100_000_000));
        jdbcClient
                .sql("UPDATE checkouts SET recipient_phone = :phone WHERE customer_keycloak_sub = :sub")
                .param("phone", phone)
                .param("sub", customer)
                .update();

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
        mockMvc.perform(get("/api/v1/admin/orders")
                        .param("q", phone)
                        .param("status", "SHIPPED")
                        .with(asAdmin()))
                .andExpect(jsonPath("$.totalItems").value(0));
        for (String text : List.of(phone.substring(0, 6), order.toString() + "0", "a1b2-", "%", "ไทย")) {
            mockMvc.perform(get("/api/v1/admin/orders").param("q", text).with(asAdmin()))
                    .andExpect(jsonPath("$.totalItems").value(0));
        }
        for (String text : List.of(
                order.toString(),
                order.toString().substring(0, 9),
                order.toString().substring(0, 16))) {
            mockMvc.perform(get("/api/v1/orders").param("number", text).with(asCustomer(customer)))
                    .andExpect(jsonPath("$.totalItems").value(1));
        }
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
            List<Callable<UUID>> requests = IntStream.range(0, 6)
                    .<Callable<UUID>>mapToObj(i ->
                            () -> placed(checkout("key-00001", "10.00", shirt).andExpect(status().isAccepted())))
                    .toList();
            List<UUID> ids = executor.invokeAll(requests).stream()
                    .map(result -> result.resultNow())
                    .toList();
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
        mockMvc.perform(post("/api/v1/checkout")
                        .with(asCustomer(customer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body("15.00", shirt)))
                .andExpect(status().isBadRequest());
        for (String phone : List.of("08123ABCDE", "081-234-5678", "081234567", "1812345678")) {
            mockMvc.perform(post("/api/v1/checkout")
                            .with(asCustomer(customer))
                            .header(HttpHeaderNames.IDEMPOTENCY_KEY, "key-00001")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body("15.00", shirt).replace("0812345678", phone)))
                    .andExpect(status().isBadRequest());
        }

        downstream.variants.put(
                shirt.variantId(),
                new VariantSnapshot(
                        shirt.variantId(),
                        shirt.productId(),
                        "slug",
                        "Shirt",
                        "",
                        "SKU",
                        shirt.price(),
                        null,
                        shirt.shopId(),
                        "Shop",
                        100,
                        shirt.shippingOptions(),
                        null,
                        "seller",
                        false,
                        false,
                        null,
                        null,
                        null,
                        null));
        checkout("key-00001", "15.00", shirt).andExpect(status().isConflict());
        assertThat(jdbcClient
                        .sql("SELECT count(*) FROM checkouts WHERE customer_keycloak_sub = :sub")
                        .param("sub", customer)
                        .query(Long.class)
                        .single())
                .isZero();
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

        jdbcClient
                .sql("UPDATE checkouts SET payment_expires_at = now() - interval '1 second' WHERE id = :id")
                .param("id", open)
                .update();
        checkoutUseCase.cancelExpired();
        checkoutUseCase.cancelExpired();
        assertThat(checkoutStatus(open)).isEqualTo("CANCELLED");

        UUID latePayment = paymentDecided(open, true);
        await().atMost(TIMEOUT)
                .until(() -> jdbcClient
                                .sql("SELECT count(*) FROM processed_events WHERE event_id = :id")
                                .param("id", latePayment)
                                .query(Long.class)
                                .single()
                        == 1);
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

        jdbcClient
                .sql("UPDATE checkouts SET created_at = now() - interval '5 minutes 1 second' WHERE id = :id")
                .param("id", unanswered)
                .update();
        checkoutUseCase.cancelExpired();
        checkoutUseCase.cancelExpired();
        mockMvc.perform(get("/api/v1/checkout/{id}", unanswered).with(asCustomer(customer)))
                .andExpect(jsonPath("$.status").value("CANCELLED"))
                .andExpect(jsonPath("$.cancelReason").value("STOCK_TIMEOUT"));
        assertThat(cartVariantIds()).containsExactly(shirt.variantId());

        UUID lateAnswer = stockDecided(unanswered, true);
        await().atMost(TIMEOUT)
                .until(() -> jdbcClient
                                .sql("SELECT count(*) FROM processed_events WHERE event_id = :id")
                                .param("id", lateAnswer)
                                .query(Long.class)
                                .single()
                        == 1);
        assertThat(publishedStatuses(unanswered)).containsExactly("PENDING_STOCK", "CANCELLED");
    }

    @Test
    void answers503AndPlacesNothingWhileCatalogIsDown() throws Exception {
        VariantSnapshot shirt = variant(UUID.randomUUID(), "10.00", "0.00");
        addToCart(shirt, 1);
        downstream.catalogDown = true;
        try {
            mockMvc.perform(get("/api/v1/cart").with(asCustomer(customer))).andExpect(status().isServiceUnavailable());
            checkout("key-00001", "10.00", shirt).andExpect(status().isServiceUnavailable());
        } finally {
            downstream.catalogDown = false;
        }
        checkout("key-00001", "10.00", shirt).andExpect(status().isAccepted());
    }

    @Test
    void theCartCanStillBeSeenAndOrderedWhileNobodyKnowsTheStock() throws Exception {
        VariantSnapshot shirt = variant(UUID.randomUUID(), "10.00", "0.00");
        addToCart(shirt, 1);
        downstream.inventoryDown = true;
        try {
            mockMvc.perform(get("/api/v1/cart").with(asCustomer(customer)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.shops[0].items[0].lineTotal").value(10.0))
                    .andExpect(jsonPath("$.shops[0].items[0].available").value(nullValue()));
            checkout("key-00001", "10.00", shirt).andExpect(status().isAccepted());
        } finally {
            downstream.inventoryDown = false;
        }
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
                .andExpect(jsonPath("$.items[0].shipTo.address").value("Bangkok 10110"))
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
        assertThat(news(order)).containsExactly("PAID", "SHIPPED", "COMPLETED");
        expectPendingEarnings(seller, 0, 0);
        sellerShips(order, seller).andExpect(status().isConflict());
        mockMvc.perform(get("/api/v1/seller/orders").with(asSeller(seller)))
                .andExpect(jsonPath("$.items[0].shipTo").isEmpty());
    }

    @Test
    void parcelsHaveATrackingNumberThatTheSellerCanCorrect() throws Exception {
        VariantSnapshot shirt = variant(UUID.randomUUID(), "10.00", "5.00");
        String seller = shirt.sellerKeycloakSub();
        UUID order = paidOrder(shirt, "key-00001");
        String wrongNumber = "{\"carrier\":\"KEX\",\"trackingNumber\":\"%s\"}";
        for (String body : List.of(
                "{}",
                "{\"carrier\":\"KEX\"}",
                "{\"carrier\":\"PIGEON\",\"trackingNumber\":\"TH123456\"}",
                "{\"trackingNumber\":\"TH123456\"}",
                wrongNumber.formatted("TH1"),
                wrongNumber.formatted("TH 123456"))) {
            shipment(post("/api/v1/seller/orders/{id}/ship", order), seller, body)
                    .andExpect(status().isBadRequest());
        }
        String corrected = "{\"carrier\":\"KEX\",\"trackingNumber\":\"KEX-000111\"}";
        shipment(put("/api/v1/seller/orders/{id}/shipment", order), seller, corrected)
                .andExpect(status().isConflict());

        sellerShips(order, seller)
                .andExpect(jsonPath("$.order.shipment.trackingNumber").value("TH0123456789A"));
        shipment(put("/api/v1/seller/orders/{id}/shipment", order), "another-seller", corrected)
                .andExpect(status().isNotFound());
        shipment(put("/api/v1/seller/orders/{id}/shipment", order), seller, corrected)
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/orders").with(asCustomer(customer)))
                .andExpect(jsonPath("$.items[0].status").value("SHIPPED"))
                .andExpect(jsonPath("$.items[0].shipment.carrier").value("KEX"))
                .andExpect(jsonPath("$.items[0].shipment.trackingNumber").value("KEX-000111"));

        UUID delivered = paidOrder(shirt, "key-00002");
        shipment(post("/api/v1/seller/orders/{id}/ship", delivered), seller, "{\"carrier\":\"SHOP\"}")
                .andExpect(jsonPath("$.order.shipment.carrier").value("SHOP"))
                .andExpect(jsonPath("$.order.shipment.trackingNumber").isEmpty());
    }

    @Test
    void sellersSeeWhatTheySoldPerDayAndWhatSellsBest() throws Exception {
        VariantSnapshot shirt = variant(UUID.randomUUID(), "10.00", "5.00");
        String seller = shirt.sellerKeycloakSub();
        UUID lastWeek = paidOrder(shirt, UUID.randomUUID().toString());
        jdbcClient
                .sql("UPDATE orders SET created_at = created_at - INTERVAL '6 days' WHERE id = :id")
                .param("id", lastWeek)
                .update();
        paidOrder(shirt, UUID.randomUUID().toString());
        orderAction("cancel", paidOrder(shirt, UUID.randomUUID().toString()), asCustomer(customer))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/seller/orders/summary").param("days", "7").with(asSeller(seller)))
                .andExpect(jsonPath("$.days.length()").value(7))
                .andExpect(jsonPath("$.days[0].orders").value(1))
                .andExpect(jsonPath("$.days[1].orders").value(0))
                .andExpect(jsonPath("$.days[6].orders").value(1))
                .andExpect(jsonPath("$.days[6].sales").value(10.0))
                .andExpect(jsonPath("$.bestSellers[0].productId")
                        .value(shirt.productId().toString()))
                .andExpect(jsonPath("$.bestSellers[0].units").value(2));
        mockMvc.perform(get("/api/v1/seller/orders/summary").param("days", "6").with(asSeller(seller)))
                .andExpect(jsonPath("$.bestSellers[0].units").value(1));
        mockMvc.perform(get("/api/v1/seller/orders/summary").with(asSeller("another-seller")))
                .andExpect(jsonPath("$.days.length()").value(30))
                .andExpect(jsonPath("$.bestSellers").isEmpty());
        mockMvc.perform(get("/api/v1/seller/orders/summary").with(asCustomer(customer)))
                .andExpect(status().isForbidden());

        // Three times into a cart, once more than it was bought; the cancelled order does not count
        String other = UUID.randomUUID().toString();
        mockMvc.perform(get("/api/v1/seller/orders/interest")
                        .param("days", "7")
                        .with(asSeller(seller))
                        .param("productIds", shirt.productId().toString(), other))
                .andExpect(jsonPath("$.total.carted").value(3))
                .andExpect(jsonPath("$.total.bought").value(2))
                .andExpect(jsonPath("$.products.length()").value(1))
                .andExpect(jsonPath("$.products[0].carted").value(3))
                .andExpect(jsonPath("$.products[0].bought").value(2));
        mockMvc.perform(get("/api/v1/seller/orders/interest").param("days", "6").with(asSeller(seller)))
                .andExpect(jsonPath("$.total.bought").value(1))
                .andExpect(jsonPath("$.products").isEmpty());
        mockMvc.perform(get("/api/v1/seller/orders/interest").with(asSeller("another-seller")))
                .andExpect(jsonPath("$.total.carted").value(0));
        mockMvc.perform(get("/api/v1/seller/orders/interest").with(asCustomer(customer)))
                .andExpect(status().isForbidden());

        LocalDate today = LocalDate.now(ZoneId.of("Asia/Bangkok"));
        orderReport(seller, today.minusDays(6), today)
                .andExpect(jsonPath("$.length()").value(3))
                .andExpect(jsonPath("$[0].id").value(lastWeek.toString()))
                .andExpect(jsonPath("$[0].units").value(1))
                .andExpect(jsonPath("$[0].products").value(containsString(" x1")))
                .andExpect(jsonPath("$[0].total").value(15.0))
                .andExpect(jsonPath("$[0].refund").isEmpty())
                .andExpect(jsonPath("$[2].status").value("CANCELLED"))
                .andExpect(jsonPath("$[2].refund").value(15.0));
        orderReport(seller, today, today).andExpect(jsonPath("$.length()").value(2));
        orderReport("another-seller", today, today).andExpect(jsonPath("$").isEmpty());
    }

    private ResultActions orderReport(String seller, LocalDate from, LocalDate to) throws Exception {
        return mockMvc.perform(get("/api/v1/seller/orders/report")
                .param("from", from.toString())
                .param("to", to.toString())
                .with(asSeller(seller)));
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

        mockMvc.perform(post("/api/v1/orders/{id}/cancel", shirtOrder)
                        .with(asCustomer(customer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"simulatedRefundOutcome\":\"FAILURE\",\"refundToWallet\":true}"))
                .andExpect(jsonPath("$.status").value("CANCELLED"))
                .andExpect(jsonPath("$.cancelReason").value("CUSTOMER_CANCELLED"))
                .andExpect(jsonPath("$.refundStatus").value("PENDING"));
        orderAction("cancel", shirtOrder, asCustomer(customer)).andExpect(status().isOk());
        assertThat(jdbcClient
                        .sql("""
                        SELECT (payload -> 'payload' ->> 'refundAmount') || ' '
                            || (payload -> 'payload' -> 'items' -> 0 ->> 'quantity') || ' '
                            || (payload -> 'payload' ->> 'simulatedRefundOutcome') || ' '
                            || (payload -> 'payload' ->> 'refundToWallet')
                        FROM outbox_events WHERE aggregate_id = :id AND event_type = :topic
                        """)
                        .param("id", shirtOrder.toString())
                        .param("topic", OrderCancelledEvent.TOPIC)
                        .query(String.class)
                        .list())
                .containsExactly("25.00 2 FAILURE true");
        assertThat(orderStatus(orderOf(checkout, mug))).isEqualTo("PAID");

        refundChanged(shirtOrder, RefundStatusChangedEvent.Status.FAILED);
        awaitRefund(shirtOrder, "FAILED");
        refundChanged(shirtOrder, RefundStatusChangedEvent.Status.SUCCEEDED);
        awaitRefund(shirtOrder, "SUCCEEDED");
    }

    @Test
    void theTimeToSendAPreOrderBeginsWhenTheShopHasIt() throws Exception {
        LocalDate shipsOn = LocalDate.now(ZoneId.of("Asia/Bangkok")).plusDays(20);
        VariantSnapshot shirt = variant(UUID.randomUUID(), "10.00", "0.00");
        VariantSnapshot ahead = new VariantSnapshot(
                shirt.variantId(),
                shirt.productId(),
                "slug",
                "Shirt",
                "",
                "SKU",
                shirt.price(),
                null,
                shirt.shopId(),
                "Shop",
                100,
                shirt.shippingOptions(),
                null,
                shirt.sellerKeycloakSub(),
                true,
                false,
                null,
                null,
                null,
                shipsOn);
        downstream.variants.put(ahead.variantId(), ahead);
        UUID order = paidOrder(ahead, "key-00001");
        moveBack(order, "30 days");
        orderLifecycle.cancelUnshipped();
        assertThat(orderStatus(order)).isEqualTo("PAID");
        mockMvc.perform(get("/api/v1/seller/orders").with(asSeller(shirt.sellerKeycloakSub())))
                .andExpect(jsonPath("$.items[0].order.delivery.shipsOn").value(shipsOn.toString()))
                .andExpect(jsonPath("$.items[0].deadline")
                        .value(shipsOn.plusDays(7)
                                .atStartOfDay(ZoneId.of("Asia/Bangkok"))
                                .toInstant()
                                .toString()));

        // Today's order is more urgent, although it is newer
        VariantSnapshot ready = variant(shirt.shopId(), "10.00", "0.00");
        UUID today = paidOrder(ready, "key-today");
        mockMvc.perform(get("/api/v1/seller/orders/to-ship").with(asSeller(shirt.sellerKeycloakSub())))
                .andExpect(jsonPath("$.totalItems").value(2))
                .andExpect(jsonPath("$.items[0].order.id").value(today.toString()));
        jdbcClient
                .sql("UPDATE orders SET ships_on = :day WHERE id = :id")
                .param("day", shipsOn.minusDays(28))
                .param("id", order)
                .update();
        orderLifecycle.cancelUnshipped();
        assertThat(orderStatus(order)).isEqualTo("CANCELLED");

        addToCart(ahead, 1);
        mockMvc.perform(get("/api/v1/cart").with(asCustomer(customer)))
                .andExpect(jsonPath("$.shops[0].items[0].preorderShipsOn").value(shipsOn.toString()));
        mockMvc.perform(post("/api/v1/checkout/preview")
                        .with(asCustomer(customer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"variantIds\":[\"%s\"]}".formatted(ahead.variantId())))
                .andExpect(jsonPath("$.shops[0].shipsOn").value(shipsOn.toString()));
    }

    @Test
    void aShopSendsWhatItHasFirstWhenTheCustomerWantsIt() throws Exception {
        LocalDate shipsOn = LocalDate.now(ZoneId.of("Asia/Bangkok")).plusDays(20);
        VariantSnapshot shirt = variant(UUID.randomUUID(), "100.00", "30.00");
        VariantSnapshot ahead = new VariantSnapshot(
                UUID.randomUUID(),
                UUID.randomUUID(),
                "ahead",
                "Ahead",
                "",
                "SKU",
                new BigDecimal("50.00"),
                null,
                shirt.shopId(),
                shirt.shopName(),
                100,
                shirt.shippingOptions(),
                null,
                shirt.sellerKeycloakSub(),
                true,
                false,
                null,
                null,
                null,
                shipsOn);
        downstream.variants.put(ahead.variantId(), ahead);
        addToCart(ahead, 1);
        addToCart(shirt, 1);
        String together = body("180.00", shirt, ahead);
        String apart = body("210.00", shirt, ahead)
                .replace("\"postalCode\"", "\"apart\":[\"%s\"],\"postalCode\"".formatted(shirt.shopId()));
        mockMvc.perform(post("/api/v1/checkout/preview")
                        .with(asCustomer(customer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(together))
                .andExpect(jsonPath("$.grandTotal").value(180.0))
                .andExpect(jsonPath("$.shops[0].parcels.apart").value(false))
                .andExpect(jsonPath("$.shops[0].parcels.feeTogether").value(30.0))
                .andExpect(jsonPath("$.shops[0].parcels.feeApart").value(60.0));
        mockMvc.perform(post("/api/v1/checkout/preview")
                        .with(asCustomer(customer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(apart))
                .andExpect(jsonPath("$.grandTotal").value(210.0))
                .andExpect(jsonPath("$.shops.length()").value(1))
                .andExpect(jsonPath("$.shops[0].parcels.apart").value(true));

        UUID checkout = placed(checkoutBody("key-00001", apart).andExpect(status().isAccepted()));
        checkoutBody("key-00001", together).andExpect(status().isConflict());
        stockDecided(checkout, true);
        awaitStatus(checkout, "PENDING_PAYMENT");
        paymentDecided(checkout, true);
        awaitStatus(checkout, "PAID");
        mockMvc.perform(get("/api/v1/checkout/{id}", checkout).with(asCustomer(customer)))
                .andExpect(jsonPath("$.orders.length()").value(2))
                .andExpect(jsonPath("$.orders[0].items[0].variantId")
                        .value(shirt.variantId().toString()))
                .andExpect(jsonPath("$.orders[0].delivery.shipsOn").isEmpty())
                .andExpect(jsonPath("$.orders[0].total").value(130.0))
                .andExpect(jsonPath("$.orders[1].items[0].variantId")
                        .value(ahead.variantId().toString()))
                .andExpect(jsonPath("$.orders[1].delivery.shipsOn").value(shipsOn.toString()))
                .andExpect(jsonPath("$.orders[1].total").value(80.0));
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
        expectRefundRequested(unshipped);
        assertThat(news(unshipped)).containsExactly("PAID", "CANCELLED NOT_SHIPPED");
        assertThat(news(shipped)).containsExactly("PAID", "SHIPPED", "COMPLETED NOT_CONFIRMED");
        mockMvc.perform(get("/api/v1/orders").with(asCustomer(customer)))
                .andExpect(jsonPath("$.items[?(@.id == '" + unshipped + "')].cancelReason")
                        .value("NOT_SHIPPED"));
    }

    @Test
    void aReturnThatTheSellerAcceptsIsRefundedAndNotEarned() throws Exception {
        VariantSnapshot shirt = variant(UUID.randomUUID(), "10.00", "5.00");
        String seller = shirt.sellerKeycloakSub();
        UUID order = paidOrder(shirt, "key-00001");
        requestReturn(order, customer, "Torn").andExpect(status().isConflict());
        sellerShips(order, seller).andExpect(status().isOk());
        requestReturn(order, customer, " ").andExpect(status().isBadRequest());
        requestReturn(order, "someone-else", "Torn").andExpect(status().isNotFound());
        answerReturn(order, seller, "accept", "").andExpect(status().isConflict());

        requestReturn(order, customer, "Torn").andExpect(jsonPath("$.status").value("RETURN_REQUESTED"));
        requestReturn(order, customer, "Too late to change it")
                .andExpect(jsonPath("$.returnRequest.reason").value("Torn"));
        moveBack(order, "6 days 23 hours");
        orderLifecycle.completeUnconfirmed();
        returnOrders.acceptUnanswered();
        mockMvc.perform(get("/api/v1/seller/orders").with(asSeller(seller)))
                .andExpect(jsonPath("$.items[0].order.status").value("RETURN_REQUESTED"))
                .andExpect(jsonPath("$.items[0].order.returnRequest.reason").value("Torn"))
                .andExpect(jsonPath("$.items[0].shipTo").isEmpty())
                .andExpect(jsonPath("$.items[0].deadline").isNotEmpty());
        expectPendingEarnings(seller, 14.5, 0.5);

        answerReturn(order, "another-seller", "accept", "").andExpect(status().isNotFound());
        for (int request = 0; request < 2; request++) {
            answerReturn(order, seller, "accept", "")
                    .andExpect(jsonPath("$.order.status").value("RETURNED"));
        }
        orderAction("complete", order, asCustomer(customer)).andExpect(status().isConflict());
        assertThat(returnedEvents(order)).containsExactly("15.00 FAILURE true");
        assertThat(completedEvents(order)).isEmpty();
        assertThat(news(order)).containsExactly("PAID", "SHIPPED", "RETURN_REQUESTED", "RETURNED");
        expectPendingEarnings(seller, 0, 0);
        mockMvc.perform(get("/api/v1/seller/orders/summary").with(asSeller(seller)))
                .andExpect(jsonPath("$.bestSellers").isEmpty());
        refundChanged(order, RefundStatusChangedEvent.Status.SUCCEEDED);
        awaitRefund(order, "SUCCEEDED");
    }

    @Test
    void anAdminDecidesAboutAReturnThatTheSellerRefuses() throws Exception {
        VariantSnapshot shirt = variant(UUID.randomUUID(), "10.00", "5.00");
        String seller = shirt.sellerKeycloakSub();
        String overview = "/api/v1/admin/overview/order-service";
        // The other tests of this class leave orders in the same database
        String before = mockMvc.perform(get(overview).param("days", "7").with(asAdmin()))
                .andReturn()
                .getResponse()
                .getContentAsString();
        int disputed = JsonPath.read(before, "$.disputedReturns");
        int ordered = JsonPath.read(before, "$.days[6].orders");
        UUID forCustomer = disputedReturn(shirt, "key-00001");
        UUID forSeller = disputedReturn(shirt, "key-00002");
        UUID withdrawn = disputedReturn(shirt, "key-00003");
        answerReturn(forCustomer, seller, "accept", "").andExpect(status().isConflict());

        mockMvc.perform(get("/api/v1/admin/returns").with(asSeller(seller))).andExpect(status().isForbidden());
        mockMvc.perform(get(overview).with(asSeller(seller))).andExpect(status().isForbidden());
        mockMvc.perform(get(overview).param("days", "7").with(asAdmin()))
                .andExpect(jsonPath("$.disputedReturns").value(disputed + 3))
                .andExpect(jsonPath("$.days.length()").value(7))
                .andExpect(jsonPath("$.days[6].orders").value(ordered + 3))
                .andExpect(jsonPath("$.bestShops[0].orders").isNumber());
        mockMvc.perform(get("/api/v1/admin/returns").with(asAdmin()))
                .andExpect(jsonPath("$.items[0].id").value(forCustomer.toString()))
                .andExpect(jsonPath("$.items[0].returnRequest.refusal").value("It was fine"));
        orderAction("complete", withdrawn, asCustomer(customer))
                .andExpect(jsonPath("$.status").value("COMPLETED"));

        decide(forCustomer, asSeller(seller), true, "Photo").andExpect(status().isForbidden());
        decide(forCustomer, asAdmin(), true, "").andExpect(status().isBadRequest());
        decide(UUID.randomUUID(), asAdmin(), true, "Photo").andExpect(status().isNotFound());
        decide(withdrawn, asAdmin(), true, "Photo").andExpect(status().isConflict());
        decide(forCustomer, asAdmin(), true, "Photo")
                .andExpect(jsonPath("$.status").value("RETURNED"))
                .andExpect(jsonPath("$.returnRequest.decision").value("Photo"));
        decide(forCustomer, asAdmin(), false, "Changed my mind").andExpect(status().isConflict());
        decide(forSeller, asAdmin(), false, "Worn")
                .andExpect(jsonPath("$.status").value("COMPLETED"));

        assertThat(returnedEvents(forCustomer)).hasSize(1);
        assertThat(completedEvents(forCustomer)).isEmpty();
        assertThat(returnedEvents(forSeller)).isEmpty();
        assertThat(completedEvents(forSeller)).containsExactly(seller + " 14.50 0.50");
        assertThat(news(forCustomer)).endsWith("RETURN_REFUSED", "RETURNED RETURN_ACCEPTED_BY_ADMIN");
        assertThat(news(forSeller)).endsWith("RETURN_REFUSED", "COMPLETED RETURN_REJECTED_BY_ADMIN");
        mockMvc.perform(get("/api/v1/admin/actions/order-service").with(asAdmin()))
                .andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.items[0].action").value("RETURN_REJECTED"))
                .andExpect(jsonPath("$.items[1].reason").value("Photo"));
    }

    @Test
    void aReturnThatTheSellerIgnoresIsAccepted() throws Exception {
        VariantSnapshot shirt = variant(UUID.randomUUID(), "10.00", "0.00");
        UUID order = paidOrder(shirt, "key-00001");
        sellerShips(order, shirt.sellerKeycloakSub());
        requestReturn(order, customer, "Torn").andExpect(status().isOk());
        moveBack(order, "7 days 1 second");
        for (int run = 0; run < 2; run++) {
            orderLifecycle.completeUnconfirmed();
            returnOrders.acceptUnanswered();
        }
        assertThat(orderStatus(order)).isEqualTo("RETURNED");
        assertThat(returnedEvents(order)).hasSize(1);
        assertThat(news(order)).endsWith("RETURNED RETURN_NOT_ANSWERED");
    }

    @Test
    void aCustomerGetsAnotherSizeInsteadOfTheirMoney() throws Exception {
        VariantSnapshot medium = variant(UUID.randomUUID(), "10.00", "5.00");
        VariantSnapshot large = sibling(medium, "10.00");
        String seller = medium.sellerKeycloakSub();
        UUID order = paidOrder(medium, "key-00001");
        exchange(order, customer, medium, large).andExpect(status().isConflict());
        sellerShips(order, seller).andExpect(status().isOk());
        deliver(order, false);

        exchange(order, "someone-else", medium, large).andExpect(status().isNotFound());
        for (VariantSnapshot impossible :
                List.of(medium, sibling(medium, "11.00"), variant(medium.shopId(), "10.00", "5.00"))) {
            exchange(order, customer, medium, impossible)
                    .andExpect(jsonPath("$.type").value(containsString("exchange-not-possible")));
        }
        downstream.stock.put(large.variantId(), 0);
        exchange(order, customer, medium, large)
                .andExpect(jsonPath("$.type").value(containsString("exchange-sold-out")));
        downstream.stock.put(large.variantId(), 9);
        for (int request = 0; request < 2; request++) {
            exchange(order, customer, medium, large)
                    .andExpect(jsonPath("$.status").value("EXCHANGE_REQUESTED"))
                    .andExpect(jsonPath("$.exchange.replacementVariantId")
                            .value(large.variantId().toString()));
        }
        orderLifecycle.completeUnconfirmed();
        answerExchange(order, seller, "accept", "")
                .andExpect(jsonPath("$.type").value(containsString("exchange-stock-pending")));
        exchangeStockDecided(order, true);
        awaitExchange(order, "REQUESTED true");
        answerExchange(order, "another-seller", "accept", "").andExpect(status().isNotFound());
        for (int request = 0; request < 2; request++) {
            answerExchange(order, seller, "accept", "")
                    .andExpect(jsonPath("$.order.status").value("EXCHANGE_ACCEPTED"))
                    .andExpect(jsonPath("$.shipTo").isNotEmpty())
                    .andExpect(jsonPath("$.deadline").isNotEmpty());
        }
        orderAction("complete", order, asCustomer(customer)).andExpect(status().isConflict());
        expectPendingEarnings(seller, 14.5, 0.5);
        mockMvc.perform(put("/api/v1/orders/{id}/exchange/shipment", order)
                        .with(asCustomer(customer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"carrier\":\"SPX\",\"trackingNumber\":\"spx-000222\"}"))
                .andExpect(jsonPath("$.exchange.shipment.trackingNumber").value("SPX-000222"));

        String replacement = "{\"shipment\":{\"carrier\":\"KEX\",\"trackingNumber\":\"KEX-000111\"},\"restock\":true}";
        for (int request = 0; request < 2; request++) {
            answerExchange(order, seller, "ship", replacement)
                    .andExpect(jsonPath("$.order.status").value("SHIPPED"))
                    .andExpect(jsonPath("$.order.exchange.status").value("SHIPPED"))
                    .andExpect(jsonPath("$.order.shipment.trackingNumber").value("KEX-000111"))
                    .andExpect(jsonPath("$.order.shipment.progress.length()").value(0));
        }
        assertThat(exchangeEvents(order)).containsExactly("REQUESTED false", "ACCEPTED false", "SHIPPED true");
        exchange(order, customer, medium, large).andExpect(jsonPath("$.type").value(containsString("exchange-used")));

        // The new one can go back for the money, and it is the new one that goes on sale again
        requestReturn(order, customer, "Too large").andExpect(status().isOk());
        answerReturn(order, seller, "accept", "").andExpect(status().isOk());
        restock(order, seller, medium, 1).andExpect(status().isOk());
        assertThat(jdbcClient
                        .sql("""
                                SELECT payload -> 'payload' -> 'items' -> 0 ->> 'variantId' FROM outbox_events
                                WHERE aggregate_id = :id AND event_type = 'order.return-restocked.v1'
                                """)
                        .param("id", order.toString())
                        .query(String.class)
                        .single())
                .isEqualTo(large.variantId().toString());
    }

    @Test
    void anExchangeThatDoesNotHappenLeavesTheOrderAsItWas() throws Exception {
        VariantSnapshot medium = variant(UUID.randomUUID(), "10.00", "5.00");
        VariantSnapshot large = sibling(medium, "10.00");
        String seller = medium.sellerKeycloakSub();
        UUID soldOut = shippedOrder(medium, "key-00001");
        exchange(soldOut, customer, medium, large).andExpect(status().isOk());
        exchangeStockDecided(soldOut, false);
        awaitExchange(soldOut, "SOLD_OUT false");
        assertThat(orderStatus(soldOut)).isEqualTo("SHIPPED");
        // They may try another one, and take that back by keeping what they have
        exchange(soldOut, customer, medium, large)
                .andExpect(jsonPath("$.exchange.status").value("REQUESTED"));
        orderAction("complete", soldOut, asCustomer(customer))
                .andExpect(jsonPath("$.status").value("COMPLETED"));
        assertThat(exchangeEvents(soldOut))
                .containsExactly("REQUESTED false", "SOLD_OUT false", "REQUESTED false", "WITHDRAWN false");

        UUID refused = shippedOrder(medium, "key-00002");
        exchange(refused, customer, medium, large).andExpect(status().isOk());
        answerExchange(refused, seller, "refuse", "{\"reason\":\"Worn\"}")
                .andExpect(jsonPath("$.order.status").value("SHIPPED"))
                .andExpect(jsonPath("$.order.exchange.refusal").value("Worn"));
        requestReturn(refused, customer, "Torn").andExpect(jsonPath("$.status").value("RETURN_REQUESTED"));

        UUID ignored = shippedOrder(medium, "key-00003");
        exchange(ignored, customer, medium, large).andExpect(status().isOk());
        moveBack(ignored, "6 days 23 hours");
        exchangeOrders.endOverdue();
        assertThat(orderStatus(ignored)).isEqualTo("EXCHANGE_REQUESTED");
        exchangeStockDecided(ignored, true);
        awaitExchange(ignored, "REQUESTED true");
        answerExchange(ignored, seller, "accept", "").andExpect(status().isOk());
        moveBack(ignored, "14 days 1 second");
        exchangeOrders.endOverdue();
        awaitExchange(ignored, "EXPIRED true");
        assertThat(orderStatus(ignored)).isEqualTo("SHIPPED");
        assertThat(exchangeEvents(ignored)).containsExactly("REQUESTED false", "ACCEPTED false", "EXPIRED false");
        orderLifecycle.completeUnconfirmed();
        assertThat(orderStatus(ignored)).isEqualTo("SHIPPED");
    }

    private UUID shippedOrder(VariantSnapshot variant, String key) throws Exception {
        UUID order = paidOrder(variant, key);
        sellerShips(order, variant.sellerKeycloakSub()).andExpect(status().isOk());
        return order;
    }

    /** Another variant of the same product. */
    private VariantSnapshot sibling(VariantSnapshot of, String price) {
        VariantSnapshot other = new VariantSnapshot(
                UUID.randomUUID(),
                of.productId(),
                of.productSlug(),
                of.productName(),
                "Size: L",
                "SKU-L",
                new BigDecimal(price),
                null,
                of.shopId(),
                of.shopName(),
                of.weightGrams(),
                of.shippingOptions(),
                null,
                of.sellerKeycloakSub(),
                true,
                false,
                null,
                null,
                null,
                null);
        downstream.variants.put(other.variantId(), other);
        downstream.stock.put(other.variantId(), 9);
        return other;
    }

    private ResultActions exchange(UUID order, String sub, VariantSnapshot from, VariantSnapshot to) throws Exception {
        return mockMvc.perform(post("/api/v1/orders/{id}/exchange", order)
                .with(asCustomer(sub))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"variantId\":\"%s\",\"replacementVariantId\":\"%s\",\"reason\":\"Too small\"}"
                        .formatted(from.variantId(), to.variantId())));
    }

    private ResultActions answerExchange(UUID order, String seller, String answer, String body) throws Exception {
        return shipment(post("/api/v1/seller/orders/{id}/exchange/" + answer, order), seller, body);
    }

    private void exchangeStockDecided(UUID order, boolean reserved) {
        UUID exchange = jdbcClient
                .sql("SELECT id FROM order_exchanges WHERE order_id = :id ORDER BY requested_at DESC LIMIT 1")
                .param("id", order)
                .query(UUID.class)
                .single();
        send(
                ExchangeStockDecidedEvent.TOPIC,
                order,
                new ExchangeStockDecidedEvent(exchange, order, reserved, Instant.now()));
    }

    private void awaitExchange(UUID order, String expected) {
        await().atMost(TIMEOUT)
                .untilAsserted(() -> assertThat(jdbcClient
                                .sql("""
                                        SELECT status || ' ' || stock_reserved FROM order_exchanges
                                        WHERE order_id = :id ORDER BY requested_at DESC LIMIT 1
                                        """)
                                .param("id", order)
                                .query(String.class)
                                .single())
                        .isEqualTo(expected));
    }

    private List<String> exchangeEvents(UUID order) {
        return jdbcClient
                .sql("""
                        SELECT concat_ws(' ', payload -> 'payload' ->> 'status', payload -> 'payload' ->> 'restocked')
                        FROM outbox_events WHERE aggregate_id = :id AND event_type = :topic ORDER BY created_at
                        """)
                .param("id", order.toString())
                .param("topic", ExchangeChangedEvent.TOPIC)
                .query(String.class)
                .list();
    }

    @Test
    void theShopReadsWhatToWriteOnAPresentUntilItIsDelivered() throws Exception {
        VariantSnapshot mug = variant(UUID.randomUUID(), "10.00", "0.00");
        addToCart(mug, 1);
        String gift = body("10.00", mug)
                .replaceFirst("\\{", "{\"gift\":{\"message\":\" Happy birthday \",\"hidePrices\":true},");
        UUID checkout = placed(checkoutBody("key-00001", gift));
        assertThat(placed(checkoutBody("key-00001", gift))).isEqualTo(checkout);
        checkoutBody("key-00001", gift.replace("birthday", "new year")).andExpect(status().isConflict());
        stockDecided(checkout, true);
        awaitStatus(checkout, "PENDING_PAYMENT");
        paymentDecided(checkout, true);
        awaitStatus(checkout, "PAID");
        UUID order = orderId(checkout);
        mockMvc.perform(get("/api/v1/seller/orders/to-ship").with(asSeller(mug.sellerKeycloakSub())))
                .andExpect(jsonPath("$.items[0].gift.message").value("Happy birthday"))
                .andExpect(jsonPath("$.items[0].gift.hidePrices").value(true));
        mockMvc.perform(get("/api/v1/orders/{id}", order).with(asCustomer(customer)))
                .andExpect(jsonPath("$.gift.message").value("Happy birthday"));
        sellerShips(order, mug.sellerKeycloakSub()).andExpect(status().isOk());
        orderAction("complete", order, asCustomer(customer)).andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/seller/orders").with(asSeller(mug.sellerKeycloakSub())))
                .andExpect(jsonPath("$.items[0].gift").isEmpty());

        UUID plain = paidOrder(mug, "key-00002");
        mockMvc.perform(get("/api/v1/orders/{id}", plain).with(asCustomer(customer)))
                .andExpect(jsonPath("$.gift").isEmpty());
    }

    @Test
    void parcelsAreFollowedToTheCustomerAndBack() throws Exception {
        VariantSnapshot shirt = variant(UUID.randomUUID(), "10.00", "0.00");
        String seller = shirt.sellerKeycloakSub();
        UUID order = paidOrder(shirt, "key-00001");
        sellerShips(order, seller)
                .andExpect(jsonPath("$.order.shipment.progress").isArray());
        String byShop = "{\"carrier\":\"SHOP\"}";
        shipment(put("/api/v1/seller/orders/{id}/shipment", order), seller, byShop)
                .andExpect(jsonPath("$.order.shipment.progress").isEmpty());
        shipment(
                        put("/api/v1/seller/orders/{id}/shipment", order),
                        seller,
                        "{\"carrier\":\"KEX\",\"trackingNumber\":\"KEX-000111\"}")
                .andExpect(status().isOk());
        deliver(order, false);
        mockMvc.perform(get("/api/v1/orders/{id}", order).with(asCustomer(customer)))
                .andExpect(jsonPath("$.order.shipment.progress[0].step").value("PICKED_UP"))
                .andExpect(jsonPath("$.order.shipment.progress[3].step").value("DELIVERED"))
                .andExpect(jsonPath("$.order.shipment.progress[3].at").isNotEmpty());
        assertThat(news(order)).containsExactly("PAID", "SHIPPED", "DELIVERED");

        String back = "{\"carrier\":\"SPX\",\"trackingNumber\":\"spx-000222\"}";
        requestReturn(order, customer, "Torn").andExpect(status().isOk());
        sendBack(order, customer, back).andExpect(status().isConflict());
        answerReturn(order, seller, "accept", "").andExpect(status().isOk());
        sendBack(order, customer, byShop).andExpect(status().isBadRequest());
        sendBack(order, "someone-else", back).andExpect(status().isNotFound());
        sendBack(order, customer, back)
                .andExpect(jsonPath("$.returnRequest.shipment.trackingNumber").value("SPX-000222"));
        deliver(order, true);
        mockMvc.perform(get("/api/v1/seller/orders").with(asSeller(seller)))
                .andExpect(jsonPath("$.items[0].order.returnRequest.shipment.progress.length()")
                        .value(4));
        assertThat(news(order)).endsWith("RETURNED", "RETURN_DELIVERED");
    }

    private ResultActions sendBack(UUID order, String sub, String body) throws Exception {
        return mockMvc.perform(put("/api/v1/orders/{id}/return/shipment", order)
                .with(asCustomer(sub))
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }

    @Test
    void cashIsCollectedForEachParcelWhenItArrives() throws Exception {
        VariantSnapshot shirt = variant(UUID.randomUUID(), "100.00", "40.00");
        VariantSnapshot mug = variant(UUID.randomUUID(), "50.00", "10.00");
        addToCart(shirt, 1);
        addToCart(mug, 1);
        UUID checkout = placed(checkoutBody("key-00001", cashBody("200.00", shirt, mug))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.cashOnDelivery").value(true)));
        checkout("key-00001", "200.00", shirt, mug).andExpect(jsonPath("$.type").value(containsString("key-reused")));
        stockDecided(checkout, true);
        awaitStatus(checkout, "PAID");
        assertThat(publishedStatuses(checkout)).containsExactly("PENDING_STOCK", "PAID");
        assertThat(cartVariantIds()).isEmpty();

        UUID delivered = orderOf(checkout, shirt);
        sellerShips(delivered, shirt.sellerKeycloakSub())
                .andExpect(jsonPath("$.order.cash.collectedAt").isEmpty());
        assertThat(cashEvents(delivered)).isEmpty();
        deliver(delivered, false);
        assertThat(cashEvents(delivered)).containsExactly("140.00");
        markNotAccepted(delivered, shirt.sellerKeycloakSub()).andExpect(status().isConflict());
        requestReturn(delivered, customer, "Torn").andExpect(status().isOk());
        answerReturn(delivered, shirt.sellerKeycloakSub(), "accept", "").andExpect(status().isOk());
        assertThat(jdbcClient
                        .sql("""
                        SELECT (payload -> 'payload' ->> 'refundToWallet') || ' ' || (payload -> 'payload' -> 'cash' ->> 'amount')
                        FROM outbox_events WHERE aggregate_id = :id AND event_type = :topic
                        """)
                        .param("id", delivered.toString())
                        .param("topic", OrderReturnedEvent.TOPIC)
                        .query(String.class)
                        .list())
                .containsExactly("true 140.00");

        // The seller brings it, so nobody follows the parcel
        UUID confirmed = orderOf(checkout, mug);
        sellerShips(confirmed, mug.sellerKeycloakSub()).andExpect(status().isOk());
        orderAction("complete", confirmed, asCustomer(customer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.cash.collectedAt").isNotEmpty());
        orderAction("complete", confirmed, asCustomer(customer)).andExpect(status().isOk());
        assertThat(cashEvents(confirmed)).containsExactly("60.00");
        assertThat(news(confirmed)).containsExactly("CONFIRMED", "SHIPPED", "COMPLETED");

        sendBooks.send();
        jdbcClient
                .sql("UPDATE orders SET updated_at = now() - INTERVAL '2 hours' WHERE checkout_id = :id")
                .param("id", checkout)
                .update();
        jdbcClient
                .sql("UPDATE checkouts SET updated_at = now() - INTERVAL '2 hours' WHERE id = :id")
                .param("id", checkout)
                .update();
        sendBooks.send();
        assertThat(statement(checkout)).last().satisfies(sent -> {
            assertThat(sent.paid()).isTrue();
            assertThat(sent.amount()).isEqualByComparingTo("200");
        });
    }

    @Test
    void whoDoesNotAcceptParcelsPaysBeforeTheNextOne() throws Exception {
        VariantSnapshot shirt = variant(UUID.randomUUID(), "100.00", "40.00");
        String seller = shirt.sellerKeycloakSub();
        for (String key : List.of("key-00001", "key-00002")) {
            UUID order = cashOrder(shirt, key);
            markNotAccepted(order, seller).andExpect(status().isConflict());
            sellerShips(order, seller).andExpect(status().isOk());
            markNotAccepted(order, "someone-else").andExpect(status().isNotFound());
            for (int i = 0; i < 2; i++) {
                markNotAccepted(order, seller)
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.order.status").value("CANCELLED"))
                        .andExpect(jsonPath("$.order.refundStatus").isEmpty());
            }
            assertThat(news(order)).containsExactly("CONFIRMED", "SHIPPED", "CANCELLED NOT_ACCEPTED");
            assertThat(jdbcClient
                            .sql("""
                            SELECT payload -> 'payload' ->> 'refundAmount' IS NULL
                            FROM outbox_events WHERE aggregate_id = :id AND event_type = :topic
                            """)
                            .param("id", order.toString())
                            .param("topic", OrderCancelledEvent.TOPIC)
                            .query(Boolean.class)
                            .list())
                    .containsExactly(true);
        }
        mockMvc.perform(get("/api/v1/seller/orders").with(asSeller(seller)))
                .andExpect(jsonPath("$.totalItems").value(2));
        addToCart(shirt, 1);
        checkoutBody("key-00003", cashBody("140.00", shirt))
                .andExpect(jsonPath("$.type").value(containsString("cash-unavailable")));
        previewCash(shirt).andExpect(jsonPath("$.cashRefusal").value("PARCELS_NOT_ACCEPTED"));
        checkout("key-00004", "140.00", shirt).andExpect(status().isAccepted());
    }

    @Test
    void neitherPresentsNorExpensiveGoodsArePaidOnDeliveryAndSellersDoNotSeeWhatWasNeverConfirmed() throws Exception {
        VariantSnapshot shirt = variant(UUID.randomUUID(), "20000.00", "0.00");
        VariantSnapshot mug = variant(UUID.randomUUID(), "0.01", "0.00");
        addToCart(shirt, 1);
        previewCash(shirt).andExpect(jsonPath("$.cashRefusal").isEmpty());
        checkoutBody("key-00001", cashBody("20000.00", shirt).replaceFirst("\\{", "{\"gift\":{\"message\":\"Hi\"},"))
                .andExpect(jsonPath("$.type").value(containsString("cash-unavailable")));
        addToCart(mug, 1);
        previewCash(shirt, mug).andExpect(jsonPath("$.cashRefusal").value("TOO_EXPENSIVE"));

        UUID soldOut = placed(checkoutBody("key-00002", cashBody("20000.00", shirt)));
        stockDecided(soldOut, false);
        awaitStatus(soldOut, "CANCELLED");
        mockMvc.perform(get("/api/v1/seller/orders").with(asSeller(shirt.sellerKeycloakSub())))
                .andExpect(jsonPath("$.totalItems").value(0));

        // Still in the cart
        UUID confirmed = placed(checkoutBody("key-00003", cashBody("0.01", mug)));
        stockDecided(confirmed, true);
        awaitStatus(confirmed, "PAID");
        orderAction("cancel", orderId(confirmed), asCustomer(customer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.refundStatus").isEmpty());
    }

    private UUID cashOrder(VariantSnapshot variant, String key) throws Exception {
        addToCart(variant, 1);
        UUID checkout = placed(
                checkoutBody(key, cashBody(variant.price().add(fee(variant)).toString(), variant)));
        stockDecided(checkout, true);
        awaitStatus(checkout, "PAID");
        return orderId(checkout);
    }

    private static String cashBody(String expectedTotal, VariantSnapshot... variants) {
        return body(expectedTotal, variants).replaceFirst("\\{", "{\"cashOnDelivery\":true,");
    }

    private ResultActions previewCash(VariantSnapshot... variants) throws Exception {
        String ids = Arrays.stream(variants)
                .map(variant -> "\"" + variant.variantId() + "\"")
                .collect(Collectors.joining(","));
        return mockMvc.perform(post("/api/v1/checkout/preview")
                .with(asCustomer(customer))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"variantIds\":[" + ids + "]}"));
    }

    private ResultActions markNotAccepted(UUID order, String seller) throws Exception {
        return mockMvc.perform(
                post("/api/v1/seller/orders/{id}/not-accepted", order).with(asSeller(seller)));
    }

    private List<String> cashEvents(UUID order) {
        return jdbcClient
                .sql("""
                        SELECT payload -> 'payload' ->> 'amount' FROM outbox_events
                        WHERE aggregate_id = :id AND event_type = :topic
                        """)
                .param("id", order.toString())
                .param("topic", CashCollectedEvent.TOPIC)
                .query(String.class)
                .list();
    }

    /** The scheduled job may take some of the steps. */
    private void deliver(UUID order, boolean returning) {
        await().atMost(TIMEOUT).until(() -> {
            jdbcClient.sql("""
                            UPDATE parcels SET next_step_at = now() - INTERVAL '1 second'
                            WHERE order_id = :id AND is_return = :returning AND next_step_at IS NOT NULL
                            """).param("id", order).param("returning", returning).update();
            parcels.moveDue();
            return jdbcClient
                    .sql("SELECT next_step_at IS NULL FROM parcels WHERE order_id = :id AND is_return = :returning")
                    .param("id", order)
                    .param("returning", returning)
                    .query(Boolean.class)
                    .single();
        });
    }

    @Test
    void someUnitsAreReturnedAndTheRestIsEarned() throws Exception {
        UUID shop = UUID.randomUUID();
        VariantSnapshot shirt = variant(shop, "10.00", "5.00");
        VariantSnapshot mug = variant(shop, "30.00", "5.00");
        String seller = shirt.sellerKeycloakSub();
        addToCart(shirt, 2);
        addToCart(mug, 1);
        UUID checkout = placed(checkout("key-00001", "55.00", shirt, mug));
        stockDecided(checkout, true);
        awaitStatus(checkout, "PENDING_PAYMENT");
        paymentDecided(checkout, true);
        awaitStatus(checkout, "PAID");
        UUID order = orderId(checkout);
        sellerShips(order, seller).andExpect(status().isOk());

        returnUnits(order, shirt, 3)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.type").value(containsString("return-items-invalid")));
        returnUnits(order, shirt, 0).andExpect(status().isBadRequest());
        returnUnits(order, shirt, 1)
                .andExpect(jsonPath("$.returnRequest.refundAmount").value(10.0))
                .andExpect(jsonPath("$.returnRequest.items.length()").value(1));
        restock(order, seller, shirt, 1).andExpect(status().isConflict());
        for (int request = 0; request < 2; request++) {
            answerReturn(order, seller, "accept", "")
                    .andExpect(jsonPath("$.order.status").value("COMPLETED"))
                    .andExpect(jsonPath("$.order.refundStatus").value("PENDING"));
        }
        assertThat(returnedEvents(order)).containsExactly("10.00 FAILURE true");
        // 40.00 for products less 5%, and all of the delivery
        assertThat(completedEvents(order)).containsExactly(seller + " 43.00 2.00");
        assertThat(news(order)).containsExactly("PAID", "SHIPPED", "RETURN_REQUESTED", "RETURNED", "COMPLETED");
        mockMvc.perform(get("/api/v1/seller/orders/summary").with(asSeller(seller)))
                .andExpect(jsonPath("$.bestSellers.length()").value(2))
                .andExpect(jsonPath("$.bestSellers[*].units", everyItem(is(1))))
                .andExpect(jsonPath("$.days[-1:].sales").value(40.0));
        LocalDate today = LocalDate.now(ZoneId.of("Asia/Bangkok"));
        orderReport(seller, today, today).andExpect(jsonPath("$[0].refund").value(10.0));

        restock(order, seller, shirt, 2).andExpect(status().isConflict());
        restock(order, seller, mug, 1).andExpect(status().isConflict());
        restock(order, "another-seller", shirt, 1).andExpect(status().isNotFound());
        restock(order, seller, shirt, 1)
                .andExpect(jsonPath("$.order.returnRequest.items[0].restocked").value(1))
                .andExpect(jsonPath("$.order.returnRequest.restockedAt").isNotEmpty());
        restock(order, seller, shirt, 1)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.type").value(containsString("already-restocked")));
        assertThat(jdbcClient
                        .sql("""
                        SELECT payload #>> '{payload,items,0,quantity}' FROM outbox_events
                        WHERE aggregate_id = :id AND event_type = :topic
                        """)
                        .param("id", order.toString())
                        .param("topic", ReturnRestockedEvent.TOPIC)
                        .query(String.class)
                        .list())
                .containsExactly("1");
    }

    @Test
    void whoDeletesTheAccountIsForgottenButFinishedOrdersStay() throws Exception {
        VariantSnapshot variant = variant(UUID.randomUUID(), "10.00", "5.00");
        UUID finished = paidOrder(variant, "key-00001");
        sellerShips(finished, variant.sellerKeycloakSub()).andExpect(status().isOk());
        expectOpenOrders(1);
        orderAction("complete", finished, asCustomer(customer)).andExpect(status().isOk());
        expectOpenOrders(0);
        UUID open = paidOrder(variant, "key-00002");
        expectOpenOrders(1);
        addToCart(variant, 1);
        mockMvc.perform(get("/api/v1/my-data/order-service").with(asCustomer(customer)))
                .andExpect(jsonPath("$.orders.length()").value(2))
                .andExpect(jsonPath("$.orders[0].shipping_address").value("Bangkok 10110"))
                .andExpect(jsonPath("$.orders[0].items[0].quantity").value(1))
                .andExpect(jsonPath("$.cart.length()").value(1))
                .andExpect(jsonPath("$.savedForLater").isEmpty());
        moveInCart("items", variant, "save").andExpect(status().isNoContent());

        send(
                AccountDeletedEvent.TOPIC,
                UUID.randomUUID(),
                new AccountDeletedEvent(UUID.randomUUID(), customer, Instant.now()));
        await().atMost(TIMEOUT)
                .untilAsserted(() -> assertThat(addressOf(finished)).isEmpty());
        assertThat(addressOf(open)).isEqualTo("Test0812345678Bangkok 10110");
        assertThat(jdbcClient
                        .sql("SELECT count(*) FROM saved_items WHERE customer_keycloak_sub = :sub")
                        .param("sub", customer)
                        .query(Integer.class)
                        .single())
                .isZero();
        assertThat(orderStatus(finished)).isEqualTo("COMPLETED");
    }

    private void expectOpenOrders(int count) throws Exception {
        mockMvc.perform(get("/internal/v1/orders/open/count").with(asCustomer(customer)))
                .andExpect(jsonPath("$.count").value(count))
                .andDo(result -> ContractSamples.assertAnswers(
                        "http/order-open-count", result.getResponse().getContentAsString()));
    }

    private String addressOf(UUID order) {
        return jdbcClient.sql("""
                        SELECT c.recipient_name || c.recipient_phone || c.shipping_address
                        FROM checkouts c JOIN orders o ON o.checkout_id = c.id WHERE o.id = :id
                        """).param("id", order).query(String.class).single();
    }

    private ResultActions returnUnits(UUID order, VariantSnapshot variant, int quantity) throws Exception {
        return mockMvc.perform(post("/api/v1/orders/{id}/return", order)
                .with(asCustomer(customer))
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"reason":"Too small","simulatedRefundOutcome":"FAILURE","refundToWallet":true,
                         "items":[{"variantId":"%s","quantity":%d}]}
                        """.formatted(variant.variantId(), quantity)));
    }

    private ResultActions restock(UUID order, String seller, VariantSnapshot variant, int quantity) throws Exception {
        return answerReturn(
                order,
                seller,
                "restock",
                "{\"items\":[{\"variantId\":\"%s\",\"quantity\":%d}]}".formatted(variant.variantId(), quantity));
    }

    private UUID disputedReturn(VariantSnapshot variant, String key) throws Exception {
        UUID order = paidOrder(variant, key);
        sellerShips(order, variant.sellerKeycloakSub());
        requestReturn(order, customer, "Torn").andExpect(status().isOk());
        answerReturn(order, variant.sellerKeycloakSub(), "refuse", "{\"reason\":\"It was fine\"}")
                .andExpect(jsonPath("$.order.status").value("RETURN_DISPUTED"));
        return order;
    }

    private ResultActions requestReturn(UUID order, String sub, String reason) throws Exception {
        return mockMvc.perform(post("/api/v1/orders/{id}/return", order)
                .with(asCustomer(sub))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"reason\":\"%s\",\"simulatedRefundOutcome\":\"FAILURE\",\"refundToWallet\":true}"
                        .formatted(reason)));
    }

    private ResultActions answerReturn(UUID order, String seller, String answer, String body) throws Exception {
        return mockMvc.perform(post("/api/v1/seller/orders/{id}/return/" + answer, order)
                .with(asSeller(seller))
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }

    private ResultActions decide(UUID order, RequestPostProcessor user, boolean refund, String reason)
            throws Exception {
        return mockMvc.perform(post("/api/v1/admin/returns/{id}/decision", order)
                .with(user)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"refund\":%s,\"reason\":\"%s\"}".formatted(refund, reason)));
    }

    private List<String> returnedEvents(UUID order) {
        return jdbcClient
                .sql("""
                        SELECT (payload -> 'payload' ->> 'refundAmount') || ' '
                            || (payload -> 'payload' ->> 'simulatedRefundOutcome') || ' '
                            || (payload -> 'payload' ->> 'refundToWallet')
                        FROM outbox_events WHERE aggregate_id = :id AND event_type = :topic
                        """)
                .param("id", order.toString())
                .param("topic", OrderReturnedEvent.TOPIC)
                .query(String.class)
                .list();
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
        assertThat(jdbcClient
                        .sql("SELECT DISTINCT cancel_reason FROM orders WHERE id = :paid OR checkout_id = :unpaid")
                        .param("paid", paid)
                        .param("unpaid", unpaid)
                        .query(String.class)
                        .list())
                .containsExactly("SELLER_BLOCKED");
        assertThat(cartVariantIds()).contains(blocked.variantId());
        assertThat(orderStatus(shipped)).isEqualTo("SHIPPED");
        assertThat(orderStatus(paidElsewhere)).isEqualTo("PAID");
        expectRefundRequested(paid);

        // Unblocking stops it; an older block that arrives late changes nothing
        send(
                UserBlockedEvent.TOPIC,
                UUID.randomUUID(),
                new UserBlockedEvent(UUID.randomUUID(), seller, false, now.plusSeconds(1)));
        await().atMost(TIMEOUT).until(() -> !isBlocked(seller));
        orderLifecycle.onUserBlocked(UUID.randomUUID(), new UserBlockedEvent(UUID.randomUUID(), seller, true, now));
        assertThat(isBlocked(seller)).isFalse();
    }

    @Test
    void theOtherServicesAreToldOnceADayWhatTheyShouldHaveRecorded() throws Exception {
        VariantSnapshot shirt = variant(UUID.randomUUID(), "100.00", "40.00");
        VariantSnapshot mug = variant(UUID.randomUUID(), "20.00", "10.00");
        addToCart(shirt, 2);
        addToCart(mug, 1);
        UUID checkout = placed(checkout("key-00009", "270.00", shirt, mug));
        stockDecided(checkout, true);
        awaitStatus(checkout, "PENDING_PAYMENT");
        paymentDecided(checkout, true);
        awaitStatus(checkout, "PAID");
        sellerShips(orderOf(checkout, shirt), shirt.sellerKeycloakSub()).andExpect(status().isOk());
        orderAction("complete", orderOf(checkout, shirt), asCustomer(customer)).andExpect(status().isOk());
        mockMvc.perform(post("/api/v1/orders/{id}/cancel", orderOf(checkout, mug))
                        .with(asCustomer(customer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"simulatedRefundOutcome\":\"FAILURE\"}"))
                .andExpect(status().isOk());
        UUID abandoned = awaitingPayment(mug);
        cancelCheckout(abandoned, customer).andExpect(status().isOk());

        mockMvc.perform(post("/api/v1/admin/books/checks").with(asSeller("seller")))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/v1/admin/books/checks").with(asAdmin())).andExpect(status().isAccepted());
        assertThat(statement(checkout)).as("changed a moment ago").isEmpty();

        jdbcClient.sql("""
                        UPDATE checkouts SET updated_at = updated_at - INTERVAL '2 hours'
                        WHERE customer_keycloak_sub = :sub
                        """).param("sub", customer).update();
        jdbcClient.sql("""
                        UPDATE orders SET updated_at = updated_at - INTERVAL '2 hours'
                        WHERE customer_keycloak_sub = :sub
                        """).param("sub", customer).update();
        assertThat(sendBooks.sendDaily()).isPositive();
        assertThat(sendBooks.sendDaily()).as("another instance").isZero();
        assertThat(statement(checkout)).singleElement().satisfies(sent -> {
            assertThat(sent.paid()).isTrue();
            assertThat(sent.amount()).isEqualByComparingTo("270");
            assertThat(sent.orders()).hasSize(2);
            assertThat(sent.orders())
                    .filteredOn(order -> !order.cancelled())
                    .singleElement()
                    .satisfies(order -> {
                        assertThat(order.sold()).isEqualByComparingTo("240");
                        assertThat(order.refund()).isNull();
                        assertThat(order.items()).containsExactly(new OrderBooksEvent.Item(shirt.variantId(), 2));
                    });
            assertThat(sent.orders())
                    .filteredOn(OrderBooksEvent.Order::cancelled)
                    .singleElement()
                    .satisfies(order -> {
                        assertThat(order.refund()).isEqualByComparingTo("30");
                        assertThat(order.refunded()).isFalse();
                        assertThat(order.sold()).isNull();
                    });
        });
        assertThat(statement(abandoned)).singleElement().satisfies(sent -> {
            assertThat(sent.paid()).isFalse();
            assertThat(sent.orders())
                    .allSatisfy(order -> assertThat(order.refund()).isNull());
        });
    }

    private List<OrderBooksEvent.Checkout> statement(UUID checkout) {
        return jdbcClient
                .sql("SELECT payload -> 'payload' FROM outbox_events WHERE event_type = :topic")
                .param("topic", OrderBooksEvent.TOPIC)
                .query(String.class)
                .list()
                .stream()
                .flatMap(payload -> jsonMapper.readValue(payload, OrderBooksEvent.class).checkouts().stream())
                .filter(sent -> sent.checkoutId().equals(checkout))
                .toList();
    }

    private boolean isBlocked(String seller) {
        return jdbcClient
                .sql("SELECT blocked FROM user_block_states WHERE keycloak_sub = :sub")
                .param("sub", seller)
                .query(Boolean.class)
                .single();
    }

    private void expectRefundRequested(UUID order) {
        assertThat(jdbcClient
                        .sql("""
                        SELECT count(*) FROM outbox_events
                        WHERE event_type = :type AND aggregate_id = :id
                        """)
                        .param("type", OrderCancelledEvent.TOPIC)
                        .param("id", order.toString())
                        .query(Long.class)
                        .single())
                .isEqualTo(1);
    }

    /** What a consumer publishes belongs to the trace of the event it received. */
    @Test
    void consumersContinueTheTraceOfAnEvent() throws Exception {
        VariantSnapshot shirt = variant(UUID.randomUUID(), "100.00", "0.00");
        addToCart(shirt, 1);
        UUID checkout = placed(checkout("key-00001", "100.00", shirt));
        String trace = UUID.randomUUID().toString().replace("-", "");
        var event = new StockReservationDecidedEvent(checkout, true, Instant.now());
        var message = new ProducerRecord<String, String>(
                StockReservationDecidedEvent.TOPIC,
                jsonMapper.writeValueAsString(new EventEnvelope<>(
                        UUID.randomUUID(), StockReservationDecidedEvent.TOPIC, 1, Instant.now(), "req-trace", event)));
        message.headers().add("traceparent", ("00-" + trace + "-00f067aa0ba902b7-01").getBytes(StandardCharsets.UTF_8));
        // Not the template of the application: it would replace the trace with its own
        try (var producer = kafkaTemplate.getProducerFactory().createNonTransactionalProducer()) {
            producer.send(message).get();
        }
        awaitStatus(checkout, "PENDING_PAYMENT");
        assertThat(jdbcClient
                        .sql("""
                        SELECT trace_parent FROM outbox_events
                        WHERE aggregate_id = :id ORDER BY created_at DESC LIMIT 1
                        """)
                        .param("id", checkout.toString())
                        .query(String.class)
                        .single())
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
            RequestPostProcessor user =
                    list.getKey().contains("seller") ? asSeller("seller-" + shopId) : asCustomer(customer);
            mockMvc.perform(get(list.getKey())
                            .param("number", " " + number + " ")
                            .with(user))
                    .andExpect(jsonPath(list.getValue()).value(contains(paid.toString())));
            mockMvc.perform(get(list.getKey())
                            .param("status", "SHIPPED", "COMPLETED")
                            .with(user))
                    .andExpect(jsonPath(list.getValue()).value(contains(shipped.toString())));
            mockMvc.perform(get(list.getKey())
                            .param("status", "SHIPPED")
                            .param("number", number)
                            .with(user))
                    .andExpect(jsonPath("$.totalItems").value(0));
            mockMvc.perform(get(list.getKey()).param("number", "%").with(user))
                    .andExpect(jsonPath("$.totalItems").value(0));
            mockMvc.perform(get(list.getKey()).with(user))
                    .andExpect(jsonPath("$.totalItems").value(2));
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
                        () -> sellerShips(order, shirt.sellerKeycloakSub())
                                .andReturn()
                                .getResponse()
                                .getStatus(),
                        () -> orderAction("cancel", order, asCustomer(customer))
                                .andReturn()
                                .getResponse()
                                .getStatus());
                assertThat(executor.invokeAll(race).stream()
                                .map(result -> result.resultNow())
                                .toList())
                        .containsExactlyInAnyOrder(200, 409);
            }
        }
    }

    private void expectPendingEarnings(String seller, double amount, double commission) throws Exception {
        mockMvc.perform(get("/api/v1/seller/orders/pending-earnings").with(asSeller(seller)))
                .andExpect(jsonPath("$.sellerAmount", closeTo(amount, 0.001), Double.class))
                .andExpect(jsonPath("$.commission", closeTo(commission, 0.001), Double.class));
    }

    /** What other services were told about an order, with the reason if the platform did it. */
    private List<String> news(UUID order) {
        return jdbcClient
                .sql("""
                        SELECT concat_ws(' ', payload -> 'payload' ->> 'change', payload -> 'payload' ->> 'reason')
                        FROM outbox_events WHERE aggregate_id = :id AND event_type = :topic ORDER BY created_at
                        """)
                .param("id", order.toString())
                .param("topic", OrderChangedEvent.TOPIC)
                .query(String.class)
                .list();
    }

    private List<String> completedEvents(UUID order) {
        return jdbcClient
                .sql("""
                        SELECT (payload -> 'payload' ->> 'sellerKeycloakSub') || ' '
                            || (payload -> 'payload' ->> 'sellerAmount') || ' '
                            || (payload -> 'payload' ->> 'commission')
                        FROM outbox_events WHERE aggregate_id = :id AND event_type = :topic
                        """)
                .param("id", order.toString())
                .param("topic", OrderCompletedEvent.TOPIC)
                .query(String.class)
                .list();
    }

    private UUID paidOrder(VariantSnapshot variant, String key) throws Exception {
        addToCart(variant, 1);
        UUID checkout = placed(checkout(key, variant.price().add(fee(variant)).toString(), variant));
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
        return shipment(
                post("/api/v1/seller/orders/{id}/ship", order),
                seller,
                "{\"carrier\":\"FLASH_EXPRESS\",\"trackingNumber\":\"th0123456789a\"}");
    }

    private ResultActions shipment(MockHttpServletRequestBuilder request, String seller, String body) throws Exception {
        return mockMvc.perform(request.with(asSeller(seller))
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }

    private UUID orderId(UUID checkout) {
        return jdbcClient
                .sql("SELECT id FROM orders WHERE checkout_id = :id")
                .param("id", checkout)
                .query(UUID.class)
                .single();
    }

    private UUID orderOf(UUID checkout, VariantSnapshot variant) {
        return jdbcClient
                .sql("SELECT id FROM orders WHERE checkout_id = :id AND shop_id = :shop")
                .param("id", checkout)
                .param("shop", variant.shopId())
                .query(UUID.class)
                .single();
    }

    private String orderStatus(UUID order) {
        return jdbcClient
                .sql("SELECT status FROM orders WHERE id = :id")
                .param("id", order)
                .query(String.class)
                .single();
    }

    private void moveBack(UUID order, String age) {
        jdbcClient
                .sql("UPDATE orders SET status_changed_at = now() - CAST(:age AS INTERVAL) WHERE id = :id")
                .param("age", age)
                .param("id", order)
                .update();
    }

    private void refundChanged(UUID order, RefundStatusChangedEvent.Status status) {
        send(
                RefundStatusChangedEvent.TOPIC,
                order,
                new RefundStatusChangedEvent(order, UUID.randomUUID(), status, Instant.now()));
    }

    private void awaitRefund(UUID order, String expected) {
        await().atMost(TIMEOUT)
                .untilAsserted(() -> assertThat(jdbcClient
                                .sql("SELECT refund_status FROM orders WHERE id = :id")
                                .param("id", order)
                                .query(String.class)
                                .single())
                        .isEqualTo(expected));
    }

    private UUID awaitingPayment(VariantSnapshot variant) throws Exception {
        addToCart(variant, 1);
        UUID checkout =
                placed(checkout("key-00001", variant.price().add(fee(variant)).toString(), variant));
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
        VariantSnapshot variant = new VariantSnapshot(
                id,
                UUID.randomUUID(),
                "slug-" + id,
                "Product",
                "Size: M",
                "SKU",
                new BigDecimal(price),
                decimal(regularPrice),
                shopId,
                "Shop " + shopId,
                400,
                List.of(new ShippingOption(
                        Carrier.OTHER, new BigDecimal(shippingFee), BigDecimal.TEN, BigDecimal.TEN, BigDecimal.ZERO)),
                decimal(freeShippingFrom),
                "seller-" + shopId,
                true,
                false,
                "/pictures/" + id,
                null,
                null,
                null);
        downstream.variants.put(id, variant);
        return variant;
    }

    private static BigDecimal fee(VariantSnapshot variant) {
        return variant.shippingOptions().getFirst().baseFee();
    }

    private static BigDecimal decimal(String number) {
        return number == null ? null : new BigDecimal(number);
    }

    private void addToCart(VariantSnapshot variant, int quantity) throws Exception {
        mockMvc.perform(post("/api/v1/cart/items")
                        .with(asCustomer(customer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"variantId\":\"%s\",\"quantity\":%d}".formatted(variant.variantId(), quantity)))
                .andExpect(status().isNoContent());
    }

    private ResultActions checkout(String key, String expectedTotal, VariantSnapshot... variants) throws Exception {
        return mockMvc.perform(post("/api/v1/checkout")
                .with(asCustomer(customer))
                .header(HttpHeaderNames.IDEMPOTENCY_KEY, key)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body(expectedTotal, variants)));
    }

    private ResultActions checkoutBody(String key, String body) throws Exception {
        return mockMvc.perform(post("/api/v1/checkout")
                .with(asCustomer(customer))
                .header(HttpHeaderNames.IDEMPOTENCY_KEY, key)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }

    private static String body(String expectedTotal, VariantSnapshot... variants) {
        String ids = Arrays.stream(variants)
                .map(variant -> "\"" + variant.variantId() + "\"")
                .collect(Collectors.joining(","));
        return """
                {"variantIds":[%s],"expectedTotal":%s,"recipientName":"Test","phone":"0812345678","address":"Bangkok",
                 "postalCode":"10110"}
                """.formatted(ids, expectedTotal);
    }

    private UUID placed(ResultActions response) throws Exception {
        return UUID.fromString(jsonMapper
                .readTree(response.andReturn().getResponse().getContentAsByteArray())
                .path("id")
                .asString());
    }

    private UUID stockDecided(UUID checkout, boolean reserved) {
        return send(
                StockReservationDecidedEvent.TOPIC,
                checkout,
                new StockReservationDecidedEvent(checkout, reserved, Instant.now()));
    }

    private UUID paymentDecided(UUID checkout, boolean succeeded) {
        return send(
                PaymentDecidedEvent.TOPIC,
                checkout,
                new PaymentDecidedEvent(checkout, UUID.randomUUID(), succeeded, Instant.now()));
    }

    private UUID send(String topic, UUID key, Object payload) {
        UUID eventId = UUID.randomUUID();
        kafkaTemplate
                .send(
                        topic,
                        key.toString(),
                        jsonMapper.writeValueAsString(
                                new EventEnvelope<>(eventId, topic, 1, Instant.now(), null, payload)))
                .join();
        return eventId;
    }

    private void awaitStatus(UUID checkout, String expected) {
        await().atMost(TIMEOUT)
                .untilAsserted(() -> assertThat(checkoutStatus(checkout)).isEqualTo(expected));
    }

    private String checkoutStatus(UUID checkout) {
        return jdbcClient
                .sql("SELECT status FROM checkouts WHERE id = :id")
                .param("id", checkout)
                .query(String.class)
                .single();
    }

    private List<UUID> cartVariantIds() {
        return jdbcClient
                .sql("SELECT variant_id FROM cart_items WHERE customer_keycloak_sub = :sub")
                .param("sub", customer)
                .query(UUID.class)
                .list();
    }

    private List<String> publishedStatuses(UUID checkout) {
        return jdbcClient
                .sql("""
                        SELECT payload -> 'payload' ->> 'status' FROM outbox_events
                        WHERE aggregate_id = :id ORDER BY created_at
                        """)
                .param("id", checkout.toString())
                .query(String.class)
                .list();
    }

    private static RequestPostProcessor asSeller(String sub) {
        return jwt().authorities(new SimpleGrantedAuthority("ROLE_SELLER")).jwt(builder -> builder.subject(sub));
    }

    private static RequestPostProcessor asAdmin() {
        return jwt().authorities(new SimpleGrantedAuthority("ROLE_ADMIN")).jwt(builder -> builder.subject("admin"));
    }

    private static RequestPostProcessor asCustomer(String sub) {
        return jwt().authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER")).jwt(builder -> builder.subject(sub));
    }
}
