package com.apirat.shop.inventory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.apirat.shop.contracts.ContractSamples;
import com.apirat.shop.contracts.events.CheckoutStatusChangedEvent;
import com.apirat.shop.contracts.events.CheckoutStatusChangedEvent.Item;
import com.apirat.shop.contracts.events.CheckoutStatusChangedEvent.Status;
import com.apirat.shop.contracts.events.EventEnvelope;
import com.apirat.shop.contracts.events.ExchangeChangedEvent;
import com.apirat.shop.contracts.events.ExchangeStockDecidedEvent;
import com.apirat.shop.contracts.events.OrderCancelledEvent;
import com.apirat.shop.contracts.events.OrderCancelledEvent.RefundOutcome;
import com.apirat.shop.contracts.events.ProductStockChangedEvent;
import com.apirat.shop.contracts.events.ReturnRestockedEvent;
import com.apirat.shop.contracts.events.StockLowEvent;
import com.apirat.shop.contracts.events.VariantCreatedEvent;
import com.apirat.shop.contracts.http.HttpHeaderNames;
import com.apirat.shop.inventory.application.usecase.ReserveStockUseCase;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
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
@Import(InventoryServiceTestConfiguration.class)
class InventoryServiceIntegrationTest {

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
    private ReserveStockUseCase reserveStock;

    private record Variant(UUID id, UUID productId, String sellerSub) {}

    @Test
    void stockOpensFromCatalogEventAndOnlyItsSellerCanChangeIt() throws Exception {
        Variant variant = newVariant();
        mockMvc.perform(get("/api/v1/inventory/availability")
                        .param("variantIds", variant.id().toString()))
                .andExpect(status().isOk())
                .andExpect(header().exists(HttpHeaderNames.X_REQUEST_ID))
                .andExpect(jsonPath("$[0].available").value(0))
                .andDo(result -> ContractSamples.assertAnswers(
                        "http/inventory-availability", result.getResponse().getContentAsString()));

        setStock(variant, variant.sellerSub(), 5, 0)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.available").value(5));
        // Someone else's stock looks like it does not exist; a stale expected value is refused
        setStock(variant, "another-seller", 9, 5).andExpect(status().isNotFound());
        setStock(variant, variant.sellerSub(), 9, 0).andExpect(status().isConflict());
        setStock(variant, variant.sellerSub(), -1, 5).andExpect(status().isBadRequest());

        mockMvc.perform(get("/api/v1/seller/inventory")
                        .param("productId", variant.productId().toString())
                        .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER"))))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/seller/inventory")
                        .param("productId", variant.productId().toString())
                        .with(asSeller(variant.sellerSub())))
                .andExpect(jsonPath("$[0].onHand").value(5));
        mockMvc.perform(get("/api/v1/seller/inventory")
                        .param("productId", variant.productId().toString())
                        .with(asSeller("another-seller")))
                .andExpect(jsonPath("$").isEmpty());
    }

    @Test
    void theStockOfManyVariantsIsSetAtOnceButEachOnItsOwn() throws Exception {
        Variant variant = stockedVariant(3);
        Variant foreign = stockedVariant(3);
        String change = "{\"variantId\":\"%s\",\"onHand\":%d,\"expectedOnHand\":%d}";
        mockMvc.perform(put("/api/v1/seller/inventory")
                        .with(asSeller(variant.sellerSub()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("[" + change.formatted(variant.id(), 9, 3) + "," + change.formatted(variant.id(), 1, 3)
                                + "," + change.formatted(foreign.id(), 1, 3) + "]"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].code").isEmpty())
                .andExpect(jsonPath("$[1].code").value("stock-changed"))
                .andExpect(jsonPath("$[2].code").value("stock-changed"));
        assertStock(variant, 9, 0);
        assertStock(foreign, 3, 0);
        mockMvc.perform(get("/api/v1/seller/inventory")
                        .param(
                                "productId",
                                variant.productId().toString(),
                                foreign.productId().toString())
                        .with(asSeller(variant.sellerSub())))
                .andExpect(jsonPath("$.length()").value(1));
    }

    @Test
    void aNewVariantCanStartWithStock() {
        Variant variant = new Variant(UUID.randomUUID(), UUID.randomUUID(), "seller-" + UUID.randomUUID());
        send(
                VariantCreatedEvent.TOPIC,
                variant.id(),
                new VariantCreatedEvent(
                        variant.id(),
                        variant.productId(),
                        UUID.randomUUID(),
                        variant.sellerSub(),
                        "SKU",
                        7,
                        Instant.now()));
        await().atMost(TIMEOUT)
                .until(() -> jdbcClient
                                .sql("SELECT count(*) FROM stock_items WHERE variant_id = :id")
                                .param("id", variant.id())
                                .query(Long.class)
                                .single()
                        == 1);
        assertStock(variant, 7, 0);
    }

    @Test
    void anyoneCanAskWhichProductsAreNotSoldOut() throws Exception {
        Variant inStock = stockedVariant(1);
        Variant reserved = stockedVariant(1);
        Variant empty = newVariant();
        reserveStock.onCheckoutStatusChanged(
                UUID.randomUUID(),
                event(UUID.randomUUID(), Status.PENDING_STOCK, List.of(new Item(reserved.id(), 1, null))));

        mockMvc.perform(get("/api/v1/inventory/in-stock")
                        .param(
                                "productIds",
                                inStock.productId().toString(),
                                reserved.productId().toString(),
                                empty.productId().toString(),
                                UUID.randomUUID().toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0]").value(inStock.productId().toString()));
        mockMvc.perform(get("/api/v1/inventory/in-stock").param("productIds", ""))
                .andExpect(status().isBadRequest());
    }

    @Test
    void paidCheckoutTakesStockAndCancelledCheckoutReturnsIt() throws Exception {
        Variant variant = stockedVariant(5);
        UUID paid = UUID.randomUUID();
        UUID cancelled = UUID.randomUUID();
        List<Item> twoUnits = List.of(new Item(variant.id(), 2, null));

        publish(paid, Status.PENDING_STOCK, twoUnits);
        publish(cancelled, Status.PENDING_STOCK, twoUnits);
        await().atMost(TIMEOUT).untilAsserted(() -> assertStock(variant, 5, 4));
        setStock(variant, variant.sellerSub(), 3, 5).andExpect(status().isConflict());

        publish(paid, Status.PAID, twoUnits);
        publish(cancelled, Status.CANCELLED, twoUnits);
        await().atMost(TIMEOUT).untilAsserted(() -> assertStock(variant, 3, 0));
        assertThat(decision(paid)).contains(true);
    }

    @Test
    void reservationIsAllOrNothingAndCancellingARejectedOneChangesNothing() {
        Variant plenty = stockedVariant(10);
        Variant scarce = stockedVariant(1);
        UUID checkout = UUID.randomUUID();
        List<Item> items = List.of(new Item(plenty.id(), 1, null), new Item(scarce.id(), 2, null));

        reserveStock.onCheckoutStatusChanged(UUID.randomUUID(), event(checkout, Status.PENDING_STOCK, items));
        assertThat(decision(checkout)).contains(false);
        reserveStock.onCheckoutStatusChanged(UUID.randomUUID(), event(checkout, Status.CANCELLED, items));
        assertStock(plenty, 10, 0);
        assertStock(scarce, 1, 0);
    }

    @Test
    void aRequestThatArrivesAfterTheCancellationReservesNothing() {
        Variant variant = stockedVariant(5);
        UUID checkout = UUID.randomUUID();
        List<Item> items = List.of(new Item(variant.id(), 2, null));
        reserveStock.onCheckoutStatusChanged(UUID.randomUUID(), event(checkout, Status.CANCELLED, items));
        reserveStock.onCheckoutStatusChanged(UUID.randomUUID(), event(checkout, Status.PENDING_STOCK, items));
        assertStock(variant, 5, 0);
        assertThat(decision(checkout)).isEmpty();
    }

    @Test
    void redeliveredEventsAreAppliedOnce() {
        Variant variant = stockedVariant(5);
        UUID checkout = UUID.randomUUID();
        List<Item> items = List.of(new Item(variant.id(), 1, null));
        UUID reserveEvent = UUID.randomUUID();
        UUID paidEvent = UUID.randomUUID();
        for (int delivery = 0; delivery < 2; delivery++) {
            reserveStock.onCheckoutStatusChanged(reserveEvent, event(checkout, Status.PENDING_STOCK, items));
        }
        for (int delivery = 0; delivery < 2; delivery++) {
            reserveStock.onCheckoutStatusChanged(paidEvent, event(checkout, Status.PAID, items));
        }
        assertStock(variant, 4, 0);
    }

    @Test
    void concurrentCheckoutsNeverOversellOrDeadlock() throws Exception {
        Variant first = stockedVariant(5);
        Variant second = stockedVariant(5);
        List<UUID> checkouts =
                IntStream.range(0, 20).mapToObj(i -> UUID.randomUUID()).toList();
        try (var executor = Executors.newFixedThreadPool(8)) {
            List<Callable<Void>> tasks = IntStream.range(0, 20)
                    .<Callable<Void>>mapToObj(i -> () -> {
                        // Opposite line order would deadlock without a fixed locking order
                        List<Item> items = i % 2 == 0
                                ? List.of(new Item(first.id(), 1, null), new Item(second.id(), 1, null))
                                : List.of(new Item(second.id(), 1, null), new Item(first.id(), 1, null));
                        reserveStock.onCheckoutStatusChanged(
                                UUID.randomUUID(), event(checkouts.get(i), Status.PENDING_STOCK, items));
                        return null;
                    })
                    .toList();
            for (var result : executor.invokeAll(tasks)) {
                result.get();
            }
        }
        assertStock(first, 5, 5);
        assertStock(second, 5, 5);
        assertThat(checkouts.stream().filter(id -> decision(id).orElseThrow()).count())
                .isEqualTo(5);
    }

    @Test
    void cancelledPaidOrderGoesBackOnSaleEvenWhenItsEventOvertakesThePayment() {
        Variant variant = stockedVariant(5);
        UUID checkout = UUID.randomUUID();
        List<Item> items = List.of(new Item(variant.id(), 2, null));
        reserveStock.onCheckoutStatusChanged(UUID.randomUUID(), event(checkout, Status.PENDING_STOCK, items));

        UUID eventId = UUID.randomUUID();
        OrderCancelledEvent cancelled = new OrderCancelledEvent(
                UUID.randomUUID(),
                checkout,
                BigDecimal.TEN,
                List.of(new OrderCancelledEvent.Item(variant.id(), 2)),
                RefundOutcome.SUCCESS,
                false,
                Instant.now());
        reserveStock.onOrderCancelled(eventId, cancelled);
        reserveStock.onOrderCancelled(eventId, cancelled);
        reserveStock.onCheckoutStatusChanged(UUID.randomUUID(), event(checkout, Status.PAID, items));
        assertStock(variant, 5, 0);
    }

    @Test
    void returnedUnitsThatCanBeSoldAgainGoBackOnSale() {
        Variant variant = stockedVariant(1);
        UUID order = UUID.randomUUID();
        send(
                ReturnRestockedEvent.TOPIC,
                order,
                new ReturnRestockedEvent(
                        order, List.of(new ReturnRestockedEvent.Item(variant.id(), 2)), Instant.now()));
        await().atMost(TIMEOUT).untilAsserted(() -> assertStock(variant, 3, 0));
    }

    @Test
    void anExchangeKeepsTheReplacementUntilItIsSentOrGivenUp() {
        Variant sent = stockedVariant(5);
        Variant replacement = stockedVariant(3);
        UUID exchange = UUID.randomUUID();
        exchange(exchange, sent, replacement, 2, ExchangeChangedEvent.Status.REQUESTED, false);
        awaitExchangeDecision(exchange, true);
        assertStock(replacement, 3, 2);
        exchange(exchange, sent, replacement, 2, ExchangeChangedEvent.Status.ACCEPTED, false);
        exchange(exchange, sent, replacement, 2, ExchangeChangedEvent.Status.SHIPPED, true);
        await().atMost(TIMEOUT).untilAsserted(() -> assertStock(sent, 7, 0));
        assertStock(replacement, 1, 0);

        UUID tooMany = UUID.randomUUID();
        exchange(tooMany, sent, replacement, 2, ExchangeChangedEvent.Status.REQUESTED, false);
        awaitExchangeDecision(tooMany, false);
        exchange(tooMany, sent, replacement, 2, ExchangeChangedEvent.Status.SOLD_OUT, false);
        UUID refused = UUID.randomUUID();
        exchange(refused, sent, replacement, 1, ExchangeChangedEvent.Status.REQUESTED, false);
        awaitExchangeDecision(refused, true);
        assertStock(replacement, 1, 1);
        exchange(refused, sent, replacement, 1, ExchangeChangedEvent.Status.REFUSED, false);
        await().atMost(TIMEOUT).untilAsserted(() -> assertStock(replacement, 1, 0));
        assertStock(sent, 7, 0);
    }

    private void exchange(
            UUID id,
            Variant sent,
            Variant replacement,
            int quantity,
            ExchangeChangedEvent.Status status,
            boolean restocked) {
        send(
                ExchangeChangedEvent.TOPIC,
                id,
                new ExchangeChangedEvent(
                        id,
                        id,
                        "customer",
                        sent.sellerSub(),
                        "Shop",
                        sent.productId(),
                        "Shirt",
                        sent.id(),
                        replacement.id(),
                        quantity,
                        status,
                        restocked,
                        Instant.now()));
    }

    private void awaitExchangeDecision(UUID exchange, boolean expected) {
        await().atMost(TIMEOUT)
                .untilAsserted(() -> assertThat(jdbcClient
                                .sql("""
                                        SELECT (payload -> 'payload' ->> 'reserved')::boolean FROM outbox_events
                                        WHERE event_type = :topic AND payload -> 'payload' ->> 'exchangeId' = :id
                                        """)
                                .param("topic", ExchangeStockDecidedEvent.TOPIC)
                                .param("id", exchange.toString())
                                .query(Boolean.class)
                                .list())
                        .containsExactly(expected));
    }

    @Test
    void tellsOtherServicesOnlyWhenAVariantSellsOutOrComesBack() {
        Variant variant = stockedVariant(2);
        UUID first = UUID.randomUUID();
        List<Item> oneUnit = List.of(new Item(variant.id(), 1, null));
        reserveStock.onCheckoutStatusChanged(UUID.randomUUID(), event(first, Status.PENDING_STOCK, oneUnit));
        assertThat(announcedStates(variant)).containsExactly(true);

        reserveStock.onCheckoutStatusChanged(
                UUID.randomUUID(), event(UUID.randomUUID(), Status.PENDING_STOCK, oneUnit));
        reserveStock.onCheckoutStatusChanged(UUID.randomUUID(), event(first, Status.CANCELLED, oneUnit));
        assertThat(announcedStates(variant)).containsExactly(true, false, true);
    }

    @Test
    void aProductSellsOutWhenItsLastTwoVariantsAreSoldAtTheSameTime() throws Exception {
        for (int round = 0; round < 10; round++) {
            Variant red = stockedVariant(1);
            Variant blue = new Variant(UUID.randomUUID(), red.productId(), red.sellerSub());
            jdbcClient.sql("""
                            INSERT INTO stock_items SELECT :blue, product_id, shop_id, seller_keycloak_sub, on_hand, 0,
                                   created_at, updated_at FROM stock_items WHERE variant_id = :red
                            """).param("blue", blue.id()).param("red", red.id()).update();
            try (var executor = Executors.newFixedThreadPool(2)) {
                for (var sale : executor.invokeAll(List.of(red, blue).stream()
                        .<Callable<Void>>map(variant -> () -> {
                            reserveStock.onCheckoutStatusChanged(
                                    UUID.randomUUID(),
                                    event(
                                            UUID.randomUUID(),
                                            Status.PENDING_STOCK,
                                            List.of(new Item(variant.id(), 1, null))));
                            return null;
                        })
                        .toList())) {
                    sale.get();
                }
            }
            assertThat(announcedStates(red)).last().isEqualTo(false);
            assertThat(announcedVariants(red)).last().isEqualTo(List.of());
        }
    }

    @Test
    void sellersSeeTheTotalStockOfTheirOwnProducts() throws Exception {
        Variant own = stockedVariant(3);
        Variant foreign = stockedVariant(4);
        mockMvc.perform(get("/api/v1/seller/inventory/totals")
                        .with(asSeller(own.sellerSub()))
                        .param(
                                "productIds",
                                own.productId().toString(),
                                foreign.productId().toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].productId").value(own.productId().toString()))
                .andExpect(jsonPath("$[0].available").value(3));
    }

    @Test
    void sellersAreWarnedAboutTheirLowStock() throws Exception {
        Variant variant = stockedVariant(6);
        stockedVariant(1);
        mockMvc.perform(get("/api/v1/seller/inventory/low-stock").with(asSeller(variant.sellerSub())))
                .andExpect(jsonPath("$.length()").value(0));
        setStock(variant, variant.sellerSub(), 5, 6).andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/seller/inventory/low-stock").with(asSeller(variant.sellerSub())))
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].variantId").value(variant.id().toString()))
                .andExpect(jsonPath("$[0].available").value(5));
    }

    @Test
    void theSellerHearsOnceADayWhenCustomersLeaveFewUnits() throws Exception {
        Variant variant = stockedVariant(9);
        String setting = "/api/v1/seller/inventory/low-stock/" + variant.productId();
        mockMvc.perform(get(setting).with(asSeller(variant.sellerSub())))
                .andExpect(jsonPath("$.units").value(5));
        mockMvc.perform(get(setting).with(asSeller("somebody-else"))).andExpect(status().isNotFound());
        setLowAt(variant, "somebody-else", "3").andExpect(status().isNotFound());
        setLowAt(variant, variant.sellerSub(), "-1").andExpect(status().isBadRequest());

        setLowAt(variant, variant.sellerSub(), "3").andExpect(status().isNoContent());
        reserve(variant, 5);
        assertThat(lowStockNews(variant)).isZero();
        reserve(variant, 1);
        assertThat(lowStockNews(variant)).isEqualTo(1);

        // What the seller counts is no news for them, and one a day is enough
        setStock(variant, variant.sellerSub(), 20, 9).andExpect(status().isOk());
        reserve(variant, 12);
        assertThat(lowStockNews(variant)).isEqualTo(1);
        jdbcClient
                .sql(
                        "UPDATE product_stock_states SET low_told_at = low_told_at - INTERVAL '1 day' WHERE product_id = :id")
                .param("id", variant.productId())
                .update();
        setStock(variant, variant.sellerSub(), 40, 20).andExpect(status().isOk());
        reserve(variant, 20);
        assertThat(lowStockNews(variant)).isEqualTo(2);

        setLowAt(variant, variant.sellerSub(), "null").andExpect(status().isNoContent());
        mockMvc.perform(get(setting).with(asSeller(variant.sellerSub())))
                .andExpect(jsonPath("$.units").isEmpty());
        mockMvc.perform(get("/api/v1/seller/inventory/low-stock").with(asSeller(variant.sellerSub())))
                .andExpect(jsonPath("$.length()").value(0));
    }

    private void reserve(Variant variant, int quantity) {
        reserveStock.onCheckoutStatusChanged(
                UUID.randomUUID(),
                event(UUID.randomUUID(), Status.PENDING_STOCK, List.of(new Item(variant.id(), quantity, null))));
    }

    private ResultActions setLowAt(Variant variant, String sellerSub, String units) throws Exception {
        return mockMvc.perform(put("/api/v1/seller/inventory/low-stock/{id}", variant.productId())
                .with(asSeller(sellerSub))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"units\":%s}".formatted(units)));
    }

    private int lowStockNews(Variant variant) {
        return jdbcClient
                .sql("SELECT count(*) FROM outbox_events WHERE event_type = :topic AND aggregate_id = :id")
                .param("topic", StockLowEvent.TOPIC)
                .param("id", variant.productId().toString())
                .query(Integer.class)
                .single();
    }

    @Test
    void tellsWhichVariantsAreLeft() {
        Variant red = stockedVariant(1);
        Variant blue = new Variant(UUID.randomUUID(), red.productId(), red.sellerSub());
        jdbcClient.sql("""
                        INSERT INTO stock_items SELECT :blue, product_id, shop_id, seller_keycloak_sub, on_hand, 0,
                               created_at, updated_at FROM stock_items WHERE variant_id = :red
                        """).param("blue", blue.id()).param("red", red.id()).update();
        reserveStock.onCheckoutStatusChanged(
                UUID.randomUUID(),
                event(UUID.randomUUID(), Status.PENDING_STOCK, List.of(new Item(red.id(), 1, null))));

        assertThat(announcedStates(red)).containsExactly(true, true);
        assertThat(announcedVariants(red)).containsExactly(List.of(red.id()), List.of(blue.id()));
    }

    private List<List<UUID>> announcedVariants(Variant variant) {
        return jdbcClient
                .sql("""
                        SELECT ARRAY(SELECT CAST(jsonb_array_elements_text(
                                   payload -> 'payload' -> 'availableVariantIds') AS UUID)) AS variants
                        FROM outbox_events WHERE event_type = :topic AND aggregate_id = :id ORDER BY created_at
                        """)
                .param("topic", ProductStockChangedEvent.TOPIC)
                .param("id", variant.productId().toString())
                .query((rs, rowNum) -> List.of((UUID[]) rs.getArray("variants").getArray()))
                .list();
    }

    private List<Boolean> announcedStates(Variant variant) {
        return jdbcClient
                .sql("""
                        SELECT CAST(payload -> 'payload' ->> 'inStock' AS BOOLEAN) FROM outbox_events
                        WHERE event_type = :topic AND aggregate_id = :id ORDER BY created_at
                        """)
                .param("topic", ProductStockChangedEvent.TOPIC)
                .param("id", variant.productId().toString())
                .query(Boolean.class)
                .list();
    }

    private Variant newVariant() {
        Variant variant = new Variant(UUID.randomUUID(), UUID.randomUUID(), "seller-" + UUID.randomUUID());
        Instant now = Instant.now();
        send(
                VariantCreatedEvent.TOPIC,
                variant.id(),
                new VariantCreatedEvent(
                        variant.id(), variant.productId(), UUID.randomUUID(), variant.sellerSub(), "SKU", null, now));
        await().atMost(TIMEOUT)
                .until(() -> jdbcClient
                                .sql("SELECT count(*) FROM stock_items WHERE variant_id = :id")
                                .param("id", variant.id())
                                .query(Long.class)
                                .single()
                        == 1);
        return variant;
    }

    private Variant stockedVariant(int onHand) {
        Variant variant = newVariant();
        try {
            setStock(variant, variant.sellerSub(), onHand, 0).andExpect(status().isOk());
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
        return variant;
    }

    private ResultActions setStock(Variant variant, String sellerSub, int onHand, int expected) throws Exception {
        return mockMvc.perform(put("/api/v1/seller/inventory/{id}", variant.id())
                .with(asSeller(sellerSub))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"onHand\":%d,\"expectedOnHand\":%d}".formatted(onHand, expected)));
    }

    private void assertStock(Variant variant, int onHand, int reserved) {
        assertThat(jdbcClient
                        .sql("SELECT on_hand || '/' || reserved FROM stock_items WHERE variant_id = :id")
                        .param("id", variant.id())
                        .query(String.class)
                        .single())
                .isEqualTo(onHand + "/" + reserved);
    }

    private Optional<Boolean> decision(UUID checkoutId) {
        return jdbcClient
                .sql("""
                        SELECT CAST(payload -> 'payload' ->> 'reserved' AS BOOLEAN) FROM outbox_events
                        WHERE aggregate_id = :id
                        """)
                .param("id", checkoutId.toString())
                .query(Boolean.class)
                .optional();
    }

    private void publish(UUID checkoutId, Status status, List<Item> items) {
        send(CheckoutStatusChangedEvent.TOPIC, checkoutId, event(checkoutId, status, items));
    }

    private void send(String topic, UUID key, Object payload) {
        kafkaTemplate
                .send(
                        topic,
                        key.toString(),
                        jsonMapper.writeValueAsString(
                                new EventEnvelope<>(UUID.randomUUID(), topic, 1, Instant.now(), null, payload)))
                .join();
    }

    private static CheckoutStatusChangedEvent event(UUID checkoutId, Status status, List<Item> items) {
        return new CheckoutStatusChangedEvent(
                checkoutId, "customer", status, BigDecimal.TEN, items, null, Instant.now());
    }

    private static RequestPostProcessor asSeller(String sub) {
        return jwt().authorities(new SimpleGrantedAuthority("ROLE_SELLER")).jwt(builder -> builder.subject(sub));
    }
}
