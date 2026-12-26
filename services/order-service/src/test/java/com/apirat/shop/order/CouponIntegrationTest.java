package com.apirat.shop.order;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.apirat.shop.contracts.events.CouponExpiringEvent;
import com.apirat.shop.contracts.events.EventEnvelope;
import com.apirat.shop.contracts.events.OrderCompletedEvent;
import com.apirat.shop.contracts.events.PaymentDecidedEvent;
import com.apirat.shop.contracts.events.StockReservationDecidedEvent;
import com.apirat.shop.contracts.http.HttpHeaderNames;
import com.apirat.shop.order.OrderServiceTestConfiguration.FakeDownstream;
import com.apirat.shop.order.application.usecase.CollectCouponsUseCase;
import com.apirat.shop.order.domain.model.Carrier;
import com.apirat.shop.order.domain.model.MemberTier;
import com.apirat.shop.order.domain.model.Membership;
import com.apirat.shop.order.domain.model.ShippingOption;
import com.apirat.shop.order.domain.model.VariantSnapshot;
import com.jayway.jsonpath.JsonPath;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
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
class CouponIntegrationTest {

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
    private CollectCouponsUseCase collecting;

    private final String customer = "customer-" + UUID.randomUUID();

    /** Every platform coupon can be picked as a replacement, so none may leak into another test. */
    @AfterEach
    void stopCoupons() {
        jdbcClient.sql("UPDATE coupons SET active = FALSE").update();
        downstream.membership = null;
        downstream.membershipDown = false;
    }

    @Test
    void issuersManageOnlyTheirOwnCoupons() throws Exception {
        String code = code();
        String body = platformBody(terms(code, "PRODUCT", "FIXED", "10", "0", 5));
        create("admin", body, user("CUSTOMER", customer)).andExpect(status().isForbidden());
        create("admin", body, user("SELLER", "seller")).andExpect(status().isForbidden());
        UUID platform = id(create("admin", body, user("ADMIN", "admin"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.coupon.code").value(code))
                .andExpect(jsonPath("$.usedCount").value(0)));
        create(
                        "admin",
                        platformBody(terms(code.toLowerCase(), "PRODUCT", "FIXED", "10", "0", 5)),
                        user("ADMIN", "admin"))
                .andExpect(status().isConflict());
        create("admin", platformBody(terms(code(), "PRODUCT", "PERCENT", "101", "0", 5)), user("ADMIN", "admin"))
                .andExpect(status().isBadRequest());
        create("admin", body.replace("\"ALL\"", "\"SHOP\""), user("ADMIN", "admin"))
                .andExpect(status().isBadRequest());

        downstream.ownShopId = null;
        create("seller", terms(code(), "PRODUCT", "FIXED", "10", "0", 5), user("SELLER", "seller-1"))
                .andExpect(status().isNotFound());
        VariantSnapshot shirt = variant(UUID.randomUUID(), "100.00", "40.00");
        VariantSnapshot mug = variant(UUID.randomUUID(), "50.00", "30.00");
        addToCart(shirt);
        addToCart(mug);
        UUID shop = shirt.shopId();
        UUID shopCoupon = shopCoupon(shop, code(), "PRODUCT", "10");
        setActive("seller", shopCoupon, user("SELLER", "someone-else"), false).andExpect(status().isNotFound());
        setActive("seller", platform, user("SELLER", "seller-" + shop), false).andExpect(status().isNotFound());
        setActive("admin", shopCoupon, user("ADMIN", "admin"), false).andExpect(status().isNotFound());

        // Customers can pick a shop coupon only for goods of that shop, and nothing that was stopped
        usable(customer, mug)
                .andExpect(jsonPath("$[*].coupon.id").value(hasItem(platform.toString())))
                .andExpect(jsonPath("$[*].coupon.id").value(not(hasItem(shopCoupon.toString()))));
        setActive("admin", platform, user("ADMIN", "admin"), false)
                .andExpect(jsonPath("$.active").value(false));
        usable(customer, shirt)
                .andExpect(jsonPath("$[*].coupon.id").value(hasItem(shopCoupon.toString())))
                .andExpect(jsonPath("$[*].coupon.id").value(not(hasItem(platform.toString()))));
    }

    @Test
    void customersCollectCouponsAndHearADayBeforeTheyExpire() throws Exception {
        VariantSnapshot shirt = variant(UUID.randomUUID(), "100.00", "40.00");
        String own = code();
        UUID ofShop = shopCoupon(shirt.shopId(), own, "PRODUCT", "10");
        String everywhere = code();
        platformCoupon(everywhere, "PRODUCT", "FIXED", "5", 5);

        // Everybody can look, also without a login
        mockMvc.perform(get("/api/v1/coupons/offers")
                        .param("shopId", shirt.shopId().toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].code").value(own));
        UUID ofPlatform = UUID.fromString(JsonPath.read(
                        mockMvc.perform(get("/api/v1/coupons/offers"))
                                .andExpect(jsonPath("$[*].code").value(hasItem(everywhere)))
                                .andExpect(jsonPath("$[*].code").value(not(hasItem(own))))
                                .andReturn()
                                .getResponse()
                                .getContentAsString(),
                        "$[?(@.code=='%s')].id".formatted(everywhere))
                .toString()
                .replaceAll("[\\[\\]\"]", ""));

        for (int i = 0; i < 2; i++) {
            collect(customer, ofShop).andExpect(status().isNoContent());
        }
        collect(customer, ofPlatform).andExpect(status().isNoContent());
        collect(customer, UUID.randomUUID()).andExpect(status().isNotFound());
        setActive("admin", ofPlatform, user("ADMIN", "admin"), false).andExpect(status().isOk());
        collect("customer-too-late", ofPlatform).andExpect(status().isNotFound());
        collected()
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[?(@.coupon.code=='%s')].rejection".formatted(everywhere))
                        .value("INACTIVE"));
        mockMvc.perform(delete("/api/v1/coupons/{id}/collected", ofPlatform).with(user("CUSTOMER", customer)))
                .andExpect(status().isNoContent());
        collected()
                .andExpect(jsonPath("$[0].rejection").isEmpty())
                .andExpect(jsonPath("$.length()").value(1));

        collecting.remindOfExpiring();
        assertThat(reminded(own)).isEmpty();
        // One collected it in time, one when it was already about to expire, and one has used it
        String late = "customer-" + UUID.randomUUID();
        String buyer = "customer-" + UUID.randomUUID();
        jdbcClient.sql("""
                        UPDATE collected_coupons SET collected_at = now() - INTERVAL '2 days' WHERE coupon_id = :id
                        """).param("id", ofShop).update();
        jdbcClient
                .sql("UPDATE coupons SET expires_at = now() + INTERVAL '20 hours' WHERE id = :id")
                .param("id", ofShop)
                .update();
        collect(late, ofShop).andExpect(status().isNoContent());
        collect(buyer, ofShop).andExpect(status().isNoContent());
        collecting.remindOfExpiring();
        collecting.remindOfExpiring();
        assertThat(reminded(own)).containsExactly(customer);

        jdbcClient
                .sql("UPDATE coupons SET expires_at = now() - INTERVAL '1 minute' WHERE id = :id")
                .param("id", ofShop)
                .update();
        collected().andExpect(jsonPath("$.length()").value(0));
        collecting.remindOfExpiring();
        assertThat(jdbcClient
                        .sql("SELECT count(*) FROM collected_coupons WHERE coupon_id = :id")
                        .param("id", ofShop)
                        .query(Integer.class)
                        .single())
                .isZero();
    }

    @Test
    void whoUsedACollectedCouponIsNotReminded() throws Exception {
        VariantSnapshot shirt = variant(UUID.randomUUID(), "100.00", "40.00");
        String own = code();
        UUID coupon = shopCoupon(shirt.shopId(), own, "PRODUCT", "10");
        collect(customer, coupon).andExpect(status().isNoContent());
        addToCart(shirt);
        placed(checkout("key-00001", "130.00", List.of(own), shirt));
        jdbcClient
                .sql("UPDATE collected_coupons SET collected_at = now() - INTERVAL '2 days' WHERE coupon_id = :id")
                .param("id", coupon)
                .update();
        jdbcClient
                .sql("UPDATE coupons SET expires_at = now() + INTERVAL '20 hours' WHERE id = :id")
                .param("id", coupon)
                .update();
        collecting.remindOfExpiring();
        assertThat(reminded(own)).isEmpty();
    }

    private ResultActions collect(String sub, UUID coupon) throws Exception {
        return mockMvc.perform(put("/api/v1/coupons/{id}/collected", coupon).with(user("CUSTOMER", sub)));
    }

    private ResultActions collected() throws Exception {
        return mockMvc.perform(get("/api/v1/coupons/collected").with(user("CUSTOMER", customer)))
                .andExpect(status().isOk());
    }

    private List<String> reminded(String code) {
        return jdbcClient
                .sql("""
                        SELECT jsonb_array_elements_text(payload #> '{payload,recipientKeycloakSubs}')
                        FROM outbox_events WHERE event_type = :topic AND aggregate_id = :code
                        """)
                .param("topic", CouponExpiringEvent.TOPIC)
                .param("code", code)
                .query(String.class)
                .list();
    }

    @Test
    void previewReplacesAShopCouponThatNoLongerApplies() throws Exception {
        VariantSnapshot shirt = variant(UUID.randomUUID(), "100.00", "40.00");
        VariantSnapshot mug = variant(UUID.randomUUID(), "50.00", "30.00");
        addToCart(shirt);
        addToCart(mug);
        String shopCode = code();
        shopCoupon(shirt.shopId(), shopCode, "PRODUCT", "25");
        platformCoupon(code(), "PRODUCT", "FIXED", "5", 5);
        String best = code();
        platformCoupon(best, "PRODUCT", "PERCENT", "10", 5);

        preview(List.of(shopCode.toLowerCase()), shirt)
                .andExpect(jsonPath("$.grandTotal").value(115.0))
                .andExpect(jsonPath("$.appliedCoupons[0].issuer").value("SHOP"))
                .andExpect(jsonPath("$.removedCoupons").isEmpty());
        preview(List.of(shopCode), shirt, mug)
                .andExpect(jsonPath("$.removedCoupons[0].code").value(shopCode))
                .andExpect(jsonPath("$.removedCoupons[0].reason").value("OTHER_SHOP"))
                .andExpect(jsonPath("$.appliedCoupons[0].code").value(best))
                .andExpect(jsonPath("$.appliedCoupons[0].replacement").value(true))
                .andExpect(jsonPath("$.productDiscount").value(15.0))
                .andExpect(jsonPath("$.shops[0].productDiscount").value(10.0))
                .andExpect(jsonPath("$.shops[1].productDiscount").value(5.0))
                .andExpect(jsonPath("$.grandTotal").value(205.0));
        assertThat(usedCount(best)).isZero();

        // Placing never swaps coupons behind the customer's back
        checkout("key-00001", "205.00", List.of(shopCode), shirt, mug).andExpect(status().isConflict());
        checkout("key-00001", "220.00", List.of(best), shirt, mug).andExpect(status().isConflict());
        assertThat(usedCount(best)).isZero();
    }

    @Test
    void usesAreReturnedOnlyWhenEveryOrderIsCancelled() throws Exception {
        VariantSnapshot shirt = variant(UUID.randomUUID(), "100.00", "40.00");
        VariantSnapshot mug = variant(UUID.randomUUID(), "50.00", "20.00");
        String product = code();
        String shipping = code();
        platformCoupon(product, "PRODUCT", "FIXED", "10", 5);
        platformCoupon(shipping, "SHIPPING", "PERCENT", "100", 5);
        addToCart(shirt);
        addToCart(mug);

        // 10 split over 100 and 50 rounds down to 6.66, the last order takes 3.34
        UUID checkout = placed(checkout("key-00001", "140.00", List.of(product, shipping), shirt, mug)
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.shippingDiscount").value(60.0))
                .andExpect(jsonPath("$.orders[0].total").value(93.34))
                .andExpect(jsonPath("$.orders[1].total").value(46.66)));
        checkout("key-00001", "140.00", List.of(product, shipping), shirt, mug).andExpect(status().isAccepted());
        assertThat(usedCount(product)).isEqualTo(1);
        pay(checkout);

        UUID shirtOrder = orderOf(checkout, shirt);
        cancelOrder(shirtOrder).andExpect(status().isOk());
        assertThat(usedCount(product)).isEqualTo(1);
        assertThat(jdbcClient
                        .sql("""
                        SELECT payload -> 'payload' ->> 'refundAmount' FROM outbox_events
                        WHERE aggregate_id = :id AND event_type = 'order.order-cancelled.v1'
                        """)
                        .param("id", shirtOrder.toString())
                        .query(BigDecimal.class)
                        .single())
                .isEqualByComparingTo("93.34");

        // Well in the past, because the clocks of the database and of this computer may differ a little
        jdbcClient
                .sql("UPDATE coupons SET expires_at = now() - interval '1 minute' WHERE code = :code")
                .param("code", shipping)
                .update();
        for (int request = 0; request < 2; request++) {
            cancelOrder(orderOf(checkout, mug)).andExpect(status().isOk());
        }
        assertThat(usedCount(product)).isZero();
        assertThat(usedCount(shipping)).isEqualTo(1);
    }

    @Test
    void sellersBearTheDiscountOfTheirOwnCouponsButNotThatOfThePlatform() throws Exception {
        VariantSnapshot shirt = variant(UUID.randomUUID(), "100.00", "40.00");
        String own = code();
        shopCoupon(shirt.shopId(), own, "PRODUCT", "10");
        addToCart(shirt);
        pay(placed(checkout("key-00001", "130.00", List.of(own), shirt)));
        // 90 + 40 less 5% of 90
        expectPendingEarnings(shirt, 125.5, 4.5);

        String platform = code();
        platformCoupon(platform, "PRODUCT", "FIXED", "10", 5);
        addToCart(shirt);
        pay(placed(checkout("key-00002", "130.00", List.of(platform), shirt)));
        // Another 100 + 40 less 5% of 100
        expectPendingEarnings(shirt, 125.5 + 135, 4.5 + 5);
    }

    @Test
    void aPartOfAnOrderIsReturnedWithItsShareOfTheDiscount() throws Exception {
        UUID shop = UUID.randomUUID();
        VariantSnapshot shirt = variant(shop, "100.00", "40.00");
        VariantSnapshot mug = variant(shop, "300.00", "40.00");
        String own = code();
        shopCoupon(shop, own, "PRODUCT", "40");
        // The customer paid 360 for products worth 400; the shop earned 270 with the mug, less 5%, and the delivery
        assertThat(earnedAfterReturning(shirt, mug, "key-00001", own)).isEqualTo("90.00 296.50 13.50");
        String platform = code();
        platformCoupon(platform, "PRODUCT", "FIXED", "40", 5);
        assertThat(earnedAfterReturning(shirt, mug, "key-00002", platform)).isEqualTo("90.00 325.00 15.00");
    }

    @Test
    void aBundleLowersThePriceThatCouponsRefundsAndEarningsStartFrom() throws Exception {
        UUID shop = UUID.randomUUID();
        VariantSnapshot shirt = variant(shop, "100.00", "40.00");
        VariantSnapshot mug = variant(shop, "300.00", "40.00");
        RequestPostProcessor seller = user("SELLER", "seller-" + shop);
        addToCart(shirt);
        addToCart(shirt);
        addToCart(mug);
        downstream.ownShopId = shop;
        String set = "{\"name\":\" Together \",\"kind\":\"SET\",\"productIds\":[\"%s\",\"%s\"],\"percent\":10,%s}"
                .formatted(shirt.productId(), mug.productId(), "\"expiresAt\":\"2099-01-01T00:00:00Z\"");
        createBundle(set, user("CUSTOMER", customer)).andExpect(status().isForbidden());
        createBundle(set.replace("\"SET\"", "\"QUANTITY\""), seller).andExpect(status().isBadRequest());
        createBundle(set.replace("\"percent\":10", "\"percent\":91"), seller).andExpect(status().isBadRequest());
        createBundle(set, seller)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("Together"));

        // Anybody may see it on the pages of these products
        mockMvc.perform(get("/api/v1/bundles")
                        .param("shopId", shop.toString())
                        .param("productId", mug.productId().toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].percent").value(10));
        mockMvc.perform(get("/api/v1/bundles")
                        .param("shopId", shop.toString())
                        .param("productId", UUID.randomUUID().toString()))
                .andExpect(jsonPath("$").isEmpty());

        preview(List.of(), shirt)
                .andExpect(jsonPath("$.merchandiseTotal").value(200.0))
                .andExpect(jsonPath("$.bundles").isEmpty())
                .andExpect(jsonPath("$.bundleHints[0].missing").value(1));
        // One shirt and the mug are a set: 10 and 30 off. The coupon starts from the 460 that are left
        String coupon = code();
        shopCoupon(shop, coupon, "PRODUCT", "46");
        preview(List.of(coupon), shirt, mug)
                .andExpect(jsonPath("$.merchandiseTotal").value(460.0))
                .andExpect(jsonPath("$.bundles[0].discount").value(40.0))
                .andExpect(jsonPath("$.bundleHints").isEmpty())
                .andExpect(jsonPath("$.grandTotal").value(454.0));
        UUID checkout = placed(checkout("key-00001", "454.00", List.of(coupon), shirt, mug)
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.orders[0].items[0].discount").value(10.0))
                .andExpect(jsonPath("$.orders[0].items[1].discount").value(30.0)));

        // A shirt cost 95, of which 90% were paid; the shop earned the rest less 5%, and the delivery
        assertThat(earnedAfterReturningOne(checkout, shirt)).isEqualTo("85.50 352.07 16.43");

        String own = mockMvc.perform(get("/api/v1/seller/bundles").with(seller))
                .andExpect(jsonPath("$[0].orders").value(1))
                .andExpect(jsonPath("$[0].discount").value(40.0))
                .andExpect(jsonPath("$[0].active").value(true))
                .andReturn()
                .getResponse()
                .getContentAsString();
        String id = jsonMapper.readTree(own).get(0).path("bundle").path("id").asString();
        stopBundle(id, user("SELLER", "someone-else")).andExpect(status().isNotFound());
        stopBundle(id, seller).andExpect(status().isNoContent());
        addToCart(shirt);
        addToCart(mug);
        checkout("key-00002", "360.00", List.of(), shirt, mug).andExpect(status().isConflict());
        checkout("key-00002", "440.00", List.of(), shirt, mug).andExpect(status().isAccepted());
    }

    private ResultActions createBundle(String body, RequestPostProcessor user) throws Exception {
        return mockMvc.perform(post("/api/v1/seller/bundles")
                .with(user)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }

    private ResultActions stopBundle(String id, RequestPostProcessor user) throws Exception {
        return mockMvc.perform(put("/api/v1/seller/bundles/{id}/active", id)
                .with(user)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"active\":false}"));
    }

    /** What the customer gets back for {@code returned}, and what the seller and the platform earn with the rest. */
    private String earnedAfterReturning(VariantSnapshot returned, VariantSnapshot kept, String key, String coupon)
            throws Exception {
        addToCart(returned);
        addToCart(kept);
        return earnedAfterReturningOne(placed(checkout(key, "400.00", List.of(coupon), returned, kept)), returned);
    }

    private String earnedAfterReturningOne(UUID checkout, VariantSnapshot returned) throws Exception {
        pay(checkout);
        UUID order = orderOf(checkout, returned);
        RequestPostProcessor seller = user("SELLER", returned.sellerKeycloakSub());
        mockMvc.perform(post("/api/v1/seller/orders/{id}/ship", order)
                        .with(seller)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"carrier\":\"KEX\",\"trackingNumber\":\"TH0123456789\"}"))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/v1/orders/{id}/return", order)
                        .with(user("CUSTOMER", customer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"Torn\",\"items\":[{\"variantId\":\"%s\",\"quantity\":1}]}"
                                .formatted(returned.variantId())))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/v1/seller/orders/{id}/return/accept", order).with(seller))
                .andExpect(status().isOk());
        return jdbcClient
                .sql("""
                        SELECT concat_ws(' ', r.refund_amount, e.payload #>> '{payload,sellerAmount}',
                                         e.payload #>> '{payload,commission}')
                        FROM order_returns r JOIN outbox_events e ON e.aggregate_id = r.order_id::text
                        WHERE r.order_id = :order AND e.event_type = :topic
                        """)
                .param("order", order)
                .param("topic", OrderCompletedEvent.TOPIC)
                .query(String.class)
                .single();
    }

    @Test
    void pointsAreEarnedOnReceiptAndPayForAPartOfTheNextOrder() throws Exception {
        VariantSnapshot phone = variant(UUID.randomUUID(), "10099.00", "40.00");
        VariantSnapshot shirt = variant(UUID.randomUUID(), "100.00", "0.00");
        VariantSnapshot mug = variant(UUID.randomUUID(), "50.00", "0.00");
        addToCart(phone);
        preview(List.of(), phone)
                .andExpect(jsonPath("$.points.balance").value(0))
                .andExpect(jsonPath("$.points.earned").value(100));
        UUID bought = placed(checkout("key-00001", "10139.00", List.of(), phone));
        pay(bought);
        expectPoints(0);
        shipAndReceive(orderOf(bought, phone), phone);
        expectPoints(100)
                .andExpect(jsonPath("$.expiring.points").value(100))
                .andExpect(jsonPath("$.entries[0].kind").value("EARNED"));

        addToCart(shirt);
        addToCart(mug);
        preview(List.of(), shirt, mug)
                .andExpect(jsonPath("$.points.usable").value(75))
                .andExpect(jsonPath("$.pointsDiscount").value(0))
                .andExpect(jsonPath("$.grandTotal").value(150.0));
        // Only one of them can have the points
        List<Callable<UUID>> requests = IntStream.range(0, 6)
                .<Callable<UUID>>mapToObj(i -> () -> {
                    var response = checkoutWithPoints("key-1000" + i, "75.00", shirt, mug)
                            .andReturn()
                            .getResponse();
                    return response.getStatus() == 202
                            ? UUID.fromString(jsonMapper
                                    .readTree(response.getContentAsString())
                                    .path("id")
                                    .asString())
                            : null;
                })
                .toList();
        UUID checkout;
        try (var executor = Executors.newFixedThreadPool(6)) {
            List<UUID> accepted = executor.invokeAll(requests).stream()
                    .map(result -> result.resultNow())
                    .filter(Objects::nonNull)
                    .toList();
            assertThat(accepted).hasSize(1);
            checkout = accepted.getFirst();
        }
        expectPoints(25);

        // Each order gives back what it used; the points then live as long as before
        pay(checkout);
        cancelOrder(orderOf(checkout, shirt)).andExpect(status().isOk());
        cancelOrder(orderOf(checkout, shirt)).andExpect(status().isOk());
        expectPoints(75)
                .andExpect(jsonPath("$.entries[0].kind").value("RETURNED"))
                .andExpect(jsonPath("$.entries[0].points").value(50))
                .andExpect(jsonPath("$.entries[1].points").value(-75));
        assertThat(jdbcClient
                        .sql("SELECT count(DISTINCT expires_at) FROM point_lots WHERE customer_keycloak_sub = :sub")
                        .param("sub", customer)
                        .query(Integer.class)
                        .single())
                .isEqualTo(1);

        // Old points are gone, but those that come back can be used for a while
        jdbcClient
                .sql("UPDATE point_lots SET expires_at = now() - interval '1 day' WHERE customer_keycloak_sub = :sub")
                .param("sub", customer)
                .update();
        jdbcClient
                .sql("UPDATE checkouts SET points_expire_at = now() - interval '1 day' WHERE id = :id")
                .param("id", checkout)
                .update();
        expectPoints(0).andExpect(jsonPath("$.entries[*].kind").value(hasItem("EXPIRED")));
        cancelOrder(orderOf(checkout, mug)).andExpect(status().isOk());
        expectPoints(25);
        addToCart(shirt);
        UUID unpaid = placed(checkoutWithPoints("key-20000", "75.00", shirt));
        expectPoints(0);
        mockMvc.perform(post("/api/v1/checkout/{id}/cancel", unpaid).with(user("CUSTOMER", customer)))
                .andExpect(status().isOk());
        expectPoints(25);
    }

    @Test
    void theSellerEarnsTheSameWhenTheCustomerUsesPoints() throws Exception {
        UUID shop = UUID.randomUUID();
        VariantSnapshot phone = variant(shop, "20000.00", "0.00");
        VariantSnapshot shirt = variant(shop, "100.00", "0.00");
        VariantSnapshot mug = variant(shop, "300.00", "0.00");
        String own = code();
        shopCoupon(shop, own, "PRODUCT", "40");
        addToCart(phone);
        UUID first = placed(checkout("key-00001", "20000.00", List.of(), phone));
        pay(first);
        shipAndReceive(orderOf(first, phone), phone);

        addToCart(shirt);
        addToCart(mug);
        String without =
                earnedAfterReturningOne(placed(checkout("key-00002", "360.00", List.of(own), shirt, mug)), shirt);
        addToCart(shirt);
        addToCart(mug);
        String with = earnedAfterReturningOne(
                placed(checkoutWithPoints("key-00003", "180.00", List.of(own), shirt, mug)
                        .andExpect(status().isAccepted())),
                shirt);
        // 45 of the 180 points come back with the shirt, instead of 45 baht
        assertThat(without).startsWith("90.00 ");
        assertThat(with).isEqualTo(without.replaceFirst("90.00", "45.00"));
        // 200 for the phone, 2 and 1 for what was kept; 180 used
        expectPoints(200 + 2 + 1 - 180 + 45);
    }

    private ResultActions expectPoints(int balance) throws Exception {
        return mockMvc.perform(get("/api/v1/points").with(user("CUSTOMER", customer)))
                .andExpect(jsonPath("$.balance").value(balance));
    }

    private ResultActions checkoutWithPoints(String key, String total, VariantSnapshot... variants) throws Exception {
        return checkoutWithPoints(key, total, List.of(), variants);
    }

    private ResultActions checkoutWithPoints(String key, String total, List<String> codes, VariantSnapshot... variants)
            throws Exception {
        return checkout(key, total + ",\"usePoints\":true", codes, variants);
    }

    @Test
    void taxInvoicesOfAShopAreNumberedWithoutGaps() throws Exception {
        VariantSnapshot shirt = variant(UUID.randomUUID(), "107.00", "0.00");
        List<UUID> completed = new ArrayList<>();
        for (int index = 0; index < 6; index++) {
            addToCart(shirt);
            UUID checkout = placed(checkout("key-0000" + index, "107.00", List.of(), shirt));
            pay(checkout);
            completed.add(orderOf(checkout, shirt));
        }
        UUID first = completed.getFirst();
        taxInvoice(first, "1101700230708")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.type").value(containsString("tax-invoice-too-early")));
        for (UUID order : completed) {
            shipAndReceive(order, shirt);
        }
        taxInvoice(first, "1101700230705").andExpect(status().isBadRequest());
        String url = "/api/v1/orders/" + first + "/tax-invoice";
        mockMvc.perform(get(url).with(user("CUSTOMER", customer))).andExpect(status().isNoContent());

        // Everybody at once, and each of them twice
        try (var executor = Executors.newFixedThreadPool(6)) {
            List<Callable<Integer>> requests = Stream.concat(completed.stream(), completed.stream())
                    .<Callable<Integer>>map(order -> () -> taxInvoice(order, "1101700230708")
                            .andReturn()
                            .getResponse()
                            .getStatus())
                    .toList();
            assertThat(executor.invokeAll(requests).stream()
                            .map(result -> result.resultNow())
                            .toList())
                    .containsOnly(200);
        }
        assertThat(jdbcClient
                        .sql("SELECT right(number, 7) FROM tax_invoices WHERE shop_id = :shop ORDER BY number")
                        .param("shop", shirt.shopId())
                        .query(String.class)
                        .list())
                .containsExactly("-000001", "-000002", "-000003", "-000004", "-000005", "-000006");
        mockMvc.perform(get(url).with(user("CUSTOMER", customer)))
                .andExpect(jsonPath("$.name").value("Buyer Ltd."))
                .andExpect(jsonPath("$.net").value(100.0))
                .andExpect(jsonPath("$.vat").value(7.0))
                .andExpect(jsonPath("$.total").value(107.0));
        mockMvc.perform(get(url).with(user("CUSTOMER", "someone-else"))).andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/my-data/order-service").with(user("CUSTOMER", customer)))
                .andExpect(jsonPath("$.taxInvoices.length()").value(6));

        // The shop sees them by the day in Thailand
        jdbcClient
                .sql(
                        "UPDATE tax_invoices SET issued_at = '2026-11-30T17:00:00Z' WHERE shop_id = :shop AND number LIKE '%-000001'")
                .param("shop", shirt.shopId())
                .update();
        jdbcClient
                .sql(
                        "UPDATE tax_invoices SET issued_at = '2026-11-30T16:59:59Z' WHERE shop_id = :shop AND number LIKE '%-000002'")
                .param("shop", shirt.shopId())
                .update();
        shopInvoices("SELLER", shirt.sellerKeycloakSub())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].number").value(containsString("-000001")))
                .andExpect(jsonPath("$[0].name").value("Buyer Ltd."))
                .andExpect(jsonPath("$[0].vat").value(7.0));
        shopInvoices("SELLER", "another-seller").andExpect(jsonPath("$").isEmpty());
        shopInvoices("CUSTOMER", shirt.sellerKeycloakSub()).andExpect(status().isForbidden());
    }

    private ResultActions shopInvoices(String role, String sub) throws Exception {
        return mockMvc.perform(get("/api/v1/seller/orders/tax-invoices")
                .param("from", "2026-12-01")
                .param("to", "2026-12-01")
                .with(user(role, sub)));
    }

    private ResultActions taxInvoice(UUID order, String taxId) throws Exception {
        return mockMvc.perform(post("/api/v1/orders/{id}/tax-invoice", order)
                .with(user("CUSTOMER", customer))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\" Buyer Ltd. \",\"taxId\":\"%s\",\"address\":\"Bangkok\"}".formatted(taxId)));
    }

    private void shipAndReceive(UUID order, VariantSnapshot variant) throws Exception {
        mockMvc.perform(post("/api/v1/seller/orders/{id}/ship", order)
                        .with(user("SELLER", variant.sellerKeycloakSub()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"carrier\":\"KEX\",\"trackingNumber\":\"TH0123456789\"}"))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/v1/orders/{id}/complete", order).with(user("CUSTOMER", customer)))
                .andExpect(status().isOk());
    }

    private void expectPendingEarnings(VariantSnapshot variant, double amount, double commission) throws Exception {
        mockMvc.perform(get("/api/v1/seller/orders/pending-earnings").with(user("SELLER", variant.sellerKeycloakSub())))
                .andExpect(jsonPath("$.sellerAmount").value(amount))
                .andExpect(jsonPath("$.commission").value(commission));
    }

    @Test
    void lastTwoOrdersCancelledAtTheSameTimeStillReturnTheUse() throws Exception {
        VariantSnapshot shirt = variant(UUID.randomUUID(), "100.00", "0.00");
        VariantSnapshot mug = variant(UUID.randomUUID(), "50.00", "0.00");
        String code = code();
        platformCoupon(code, "PRODUCT", "FIXED", "10", 5);
        try (var executor = Executors.newFixedThreadPool(2)) {
            for (int round = 0; round < 5; round++) {
                addToCart(shirt);
                addToCart(mug);
                UUID checkout = placed(checkout("key-0000" + round, "140.00", List.of(code), shirt, mug));
                pay(checkout);
                List<Callable<Integer>> both = Stream.of(shirt, mug)
                        .<Callable<Integer>>map(variant -> () -> cancelOrder(orderOf(checkout, variant))
                                .andReturn()
                                .getResponse()
                                .getStatus())
                        .toList();
                assertThat(executor.invokeAll(both).stream()
                                .map(result -> result.resultNow())
                                .toList())
                        .containsOnly(200);
                assertThat(usedCount(code)).isZero();
            }
        }
    }

    @Test
    void cancellingBeforePaymentReturnsTheUse() throws Exception {
        VariantSnapshot shirt = variant(UUID.randomUUID(), "100.00", "0.00");
        String code = code();
        platformCoupon(code, "PRODUCT", "FIXED", "500", 1);
        addToCart(shirt);
        UUID checkout = placed(checkout("key-00001", "0", List.of(code), shirt).andExpect(status().isAccepted()));
        checkout("key-00002", "0", List.of(code), shirt).andExpect(status().isConflict());
        mockMvc.perform(post("/api/v1/checkout/{id}/cancel", checkout).with(user("CUSTOMER", customer)))
                .andExpect(status().isOk());
        assertThat(usedCount(code)).isZero();
        checkout("key-00002", "0", List.of(code), shirt).andExpect(status().isAccepted());
    }

    @Test
    void usageLimitHoldsForConcurrentCheckouts() throws Exception {
        VariantSnapshot shirt = variant(UUID.randomUUID(), "100.00", "40.00");
        String product = code();
        String shipping = code();
        platformCoupon(product, "PRODUCT", "FIXED", "10", 5);
        platformCoupon(shipping, "SHIPPING", "FIXED", "10", 100);
        addToCart(shirt);
        try (var executor = Executors.newFixedThreadPool(10)) {
            // Half of them name the coupons the other way round, which must not deadlock
            List<Callable<Integer>> requests = IntStream.range(0, 20)
                    .<Callable<Integer>>mapToObj(i -> () -> checkout(
                                    "key-%05d".formatted(i),
                                    "120.00",
                                    i % 2 == 0 ? List.of(product, shipping) : List.of(shipping, product),
                                    shirt)
                            .andReturn()
                            .getResponse()
                            .getStatus())
                    .toList();
            List<Integer> statuses = executor.invokeAll(requests).stream()
                    .map(result -> result.resultNow())
                    .toList();
            assertThat(statuses).containsOnly(202, 409);
            assertThat(statuses.stream().filter(status -> status == 202)).hasSize(5);
        }
        assertThat(usedCount(product)).isEqualTo(5);
        assertThat(usedCount(shipping)).isEqualTo(5);
        assertThat(jdbcClient
                        .sql("SELECT count(*) FROM checkouts WHERE customer_keycloak_sub = :sub")
                        .param("sub", customer)
                        .query(Long.class)
                        .single())
                .isEqualTo(5);
    }

    @Test
    void oneCustomerUsesACouponOnlyAsOftenAsAllowed() throws Exception {
        VariantSnapshot shirt = variant(UUID.randomUUID(), "100.00", "0.00");
        String code = code();
        create(
                        "admin",
                        platformBody(
                                withTerm(terms(code, "PRODUCT", "FIXED", "10", "0", 100), "\"perCustomerLimit\":2")),
                        user("ADMIN", "admin"))
                .andExpect(status().isCreated());
        addToCart(shirt);
        try (var executor = Executors.newFixedThreadPool(8)) {
            List<Callable<Integer>> requests = IntStream.range(0, 12)
                    .<Callable<Integer>>mapToObj(
                            i -> () -> checkout("key-%05d".formatted(i), "90.00", List.of(code), shirt)
                                    .andReturn()
                                    .getResponse()
                                    .getStatus())
                    .toList();
            List<Integer> statuses = executor.invokeAll(requests).stream()
                    .map(result -> result.resultNow())
                    .toList();
            assertThat(statuses).containsOnly(202, 409);
            assertThat(statuses.stream().filter(status -> status == 202)).hasSize(2);
        }
        assertThat(usedCount(code)).isEqualTo(2);
        preview(List.of(code), shirt)
                .andExpect(jsonPath("$.removedCoupons[0].reason").value("CUSTOMER_LIMIT"));
        expectUsable(code, false, shirt);

        // A cancelled checkout gives the use back
        UUID placed = jdbcClient
                .sql("SELECT id FROM checkouts WHERE customer_keycloak_sub = :sub LIMIT 1")
                .param("sub", customer)
                .query(UUID.class)
                .single();
        mockMvc.perform(post("/api/v1/checkout/{id}/cancel", placed).with(user("CUSTOMER", customer)))
                .andExpect(status().isOk());
        checkout("key-again", "90.00", List.of(code), shirt).andExpect(status().isAccepted());
    }

    @Test
    void couponCannotBeUsedBeforeItStarts() throws Exception {
        VariantSnapshot shirt = variant(UUID.randomUUID(), "100.00", "0.00");
        String code = code();
        String terms = terms(code, "PRODUCT", "FIXED", "10", "0", 5);
        create(
                        "admin",
                        platformBody(withTerm(
                                terms,
                                "\"startsAt\":\"%s\"".formatted(Instant.now().plus(Duration.ofDays(2))))),
                        user("ADMIN", "admin"))
                .andExpect(status().isBadRequest());
        create(
                        "admin",
                        platformBody(withTerm(
                                terms,
                                "\"startsAt\":\"%s\"".formatted(Instant.now().plus(Duration.ofHours(1))))),
                        user("ADMIN", "admin"))
                .andExpect(status().isCreated());
        addToCart(shirt);
        expectUsable(code, false, shirt);
        preview(List.of(code), shirt)
                .andExpect(jsonPath("$.removedCoupons[0].reason").value("NOT_STARTED"));
        checkout("key-00001", "90.00", List.of(code), shirt).andExpect(status().isConflict());

        jdbcClient
                .sql("UPDATE coupons SET starts_at = now() - interval '1 minute' WHERE code = :code")
                .param("code", code)
                .update();
        expectUsable(code, true, shirt);
        checkout("key-00001", "90.00", List.of(code), shirt).andExpect(status().isAccepted());
    }

    private static String withTerm(String terms, String term) {
        return terms.strip().replaceFirst("\\{", "{" + term + ",");
    }

    private void expectUsable(String code, boolean expected, VariantSnapshot... variants) throws Exception {
        usable(customer, variants)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.coupon.code=='%s')]".formatted(code)).value(hasSize(expected ? 1 : 0)));
    }

    private ResultActions usable(String sub, VariantSnapshot... variants) throws Exception {
        return mockMvc.perform(post("/api/v1/checkout/coupons")
                .with(user("CUSTOMER", sub))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"variantIds\":%s}".formatted(ids(variants))));
    }

    @Test
    void memberCouponsNeedATierAndCountAgainstTheMonthlyQuota() throws Exception {
        VariantSnapshot shirt = variant(UUID.randomUUID(), "100.00", "40.00");
        String silver = code();
        String shipping = code();
        memberCoupon(silver, "PRODUCT", "SILVER");
        memberCoupon(shipping, "SHIPPING", "BRONZE");
        addToCart(shirt);
        mockMvc.perform(get("/api/v1/coupons/quota").with(user("CUSTOMER", customer)))
                .andExpect(status().isNoContent());
        preview(List.of(silver), shirt)
                .andExpect(jsonPath("$.removedCoupons[0].reason").value("TIER_REQUIRED"));
        expectUsable(shipping, false, shirt);
        downstream.membership = membership(MemberTier.BRONZE, 3, Instant.parse("2027-01-01T00:00:00.123456Z"));
        expectUsable(silver, false, shirt);
        expectUsable(shipping, true, shirt);

        downstream.membership = membership(MemberTier.SILVER, 3, Instant.parse("2027-01-01T00:00:00.123456Z"));
        usable(customer, shirt).andExpect(jsonPath("$[0].discount").value(10.0));
        expectUsable(silver, true, shirt);
        UUID first = placed(checkout("key-00001", "120.00", List.of(silver, shipping), shirt)
                .andExpect(status().isAccepted()));
        expectQuotaUsed(2);
        preview(List.of(silver, shipping), shirt)
                .andExpect(jsonPath("$.appliedCoupons.length()").value(1))
                .andExpect(jsonPath("$.removedCoupons[0].reason").value("QUOTA_USED_UP"));
        expectUsable(silver, true, shirt);
        downstream.membership = membership(MemberTier.SILVER, 2, Instant.parse("2027-01-01T00:00:00.123456Z"));
        expectUsable(silver, false, shirt);

        // The next month starts from zero; the cancelled checkout returns its uses to the month it used
        downstream.membership = membership(MemberTier.SILVER, 3, Instant.parse("2027-02-01T00:00:00Z"));
        expectQuotaUsed(0);
        checkout("key-00002", "130.00", List.of(silver), shirt).andExpect(status().isAccepted());
        mockMvc.perform(post("/api/v1/checkout/{id}/cancel", first).with(user("CUSTOMER", customer)))
                .andExpect(status().isOk());
        expectQuotaUsed(1);
        downstream.membership = membership(MemberTier.SILVER, 3, Instant.parse("2027-01-01T00:00:00.123456Z"));
        expectQuotaUsed(0);
    }

    @Test
    void memberQuotaHoldsForConcurrentCheckouts() throws Exception {
        VariantSnapshot shirt = variant(UUID.randomUUID(), "100.00", "40.00");
        String product = code();
        String shipping = code();
        memberCoupon(product, "PRODUCT", "BRONZE");
        memberCoupon(shipping, "SHIPPING", "BRONZE");
        downstream.membership = membership(MemberTier.BRONZE, 2, Instant.now());
        addToCart(shirt);
        try (var executor = Executors.newFixedThreadPool(8)) {
            List<Callable<Integer>> requests = IntStream.range(0, 12)
                    .<Callable<Integer>>mapToObj(i -> () -> checkout(
                                    "key-%05d".formatted(i), "130.00", List.of(i % 2 == 0 ? product : shipping), shirt)
                            .andReturn()
                            .getResponse()
                            .getStatus())
                    .toList();
            List<Integer> statuses = executor.invokeAll(requests).stream()
                    .map(result -> result.resultNow())
                    .toList();
            assertThat(statuses).containsOnly(202, 409);
            assertThat(statuses.stream().filter(status -> status == 202)).hasSize(2);
        }
        assertThat(usedCount(product) + usedCount(shipping)).isEqualTo(2);
    }

    @Test
    void onlyMemberCouponsNeedTheUserService() throws Exception {
        VariantSnapshot shirt = variant(UUID.randomUUID(), "100.00", "0.00");
        String everyone = code();
        String members = code();
        platformCoupon(everyone, "PRODUCT", "FIXED", "10", 5);
        memberCoupon(members, "PRODUCT", "BRONZE");
        addToCart(shirt);
        downstream.membershipDown = true;
        checkout("key-00001", "90.00", List.of(members), shirt).andExpect(status().isServiceUnavailable());
        checkout("key-00001", "90.00", List.of(everyone), shirt).andExpect(status().isAccepted());
    }

    private void memberCoupon(String code, String type, String tier) throws Exception {
        create(
                        "admin",
                        "{\"scope\":\"ALL\",\"minTier\":\"%s\",\"terms\":%s}"
                                .formatted(tier, terms(code, type, "FIXED", "10", "0", 100)),
                        user("ADMIN", "admin"))
                .andExpect(status().isCreated());
    }

    private static Membership membership(MemberTier tier, int quota, Instant periodStart) {
        return new Membership(tier, quota, periodStart, periodStart.plus(Duration.ofDays(30)));
    }

    private void expectQuotaUsed(int used) throws Exception {
        mockMvc.perform(get("/api/v1/coupons/quota").with(user("CUSTOMER", customer)))
                .andExpect(jsonPath("$.used").value(used));
    }

    private static String code() {
        return UUID.randomUUID().toString().replace("-", "").substring(0, 12).toUpperCase();
    }

    private static String terms(String code, String type, String kind, String value, String minSpend, int limit) {
        return """
                {"code":"%s","type":"%s","discountKind":"%s","discountValue":%s,"minSpend":%s,"usageLimit":%d,
                 "expiresAt":"%s"}
                """.formatted(
                        code, type, kind, value, minSpend, limit, Instant.now().plus(Duration.ofDays(1)));
    }

    private static String platformBody(String terms) {
        return "{\"scope\":\"ALL\",\"terms\":" + terms + "}";
    }

    private ResultActions create(String issuer, String body, RequestPostProcessor user) throws Exception {
        return mockMvc.perform(post("/api/v1/" + issuer + "/coupons")
                .with(user)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }

    private ResultActions setActive(String issuer, UUID id, RequestPostProcessor user, boolean active)
            throws Exception {
        return mockMvc.perform(put("/api/v1/" + issuer + "/coupons/{id}/active", id)
                .with(user)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"active\":" + active + "}"));
    }

    private void platformCoupon(String code, String type, String kind, String value, int limit) throws Exception {
        create("admin", platformBody(terms(code, type, kind, value, "0", limit)), user("ADMIN", "admin"))
                .andExpect(status().isCreated());
    }

    private UUID shopCoupon(UUID shopId, String code, String type, String value) throws Exception {
        downstream.ownShopId = shopId;
        return id(create("seller", terms(code, type, "FIXED", value, "0", 5), user("SELLER", "seller-" + shopId))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.coupon.shopId").value(shopId.toString())));
    }

    private int usedCount(String code) {
        return jdbcClient
                .sql("SELECT used_count FROM coupons WHERE code = :code")
                .param("code", code)
                .query(Integer.class)
                .single();
    }

    private VariantSnapshot variant(UUID shopId, String price, String shippingFee) {
        UUID id = UUID.randomUUID();
        VariantSnapshot variant = new VariantSnapshot(
                id,
                UUID.randomUUID(),
                "slug-" + id,
                "Product",
                "",
                "SKU",
                new BigDecimal(price),
                null,
                shopId,
                "Shop",
                100,
                List.of(new ShippingOption(
                        Carrier.OTHER, new BigDecimal(shippingFee), BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO)),
                null,
                "seller-" + shopId,
                true,
                false,
                null,
                null,
                null,
                null);
        downstream.variants.put(id, variant);
        return variant;
    }

    private void addToCart(VariantSnapshot variant) throws Exception {
        mockMvc.perform(post("/api/v1/cart/items")
                        .with(user("CUSTOMER", customer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"variantId\":\"%s\",\"quantity\":1}".formatted(variant.variantId())))
                .andExpect(status().isNoContent());
    }

    private ResultActions preview(List<String> codes, VariantSnapshot... variants) throws Exception {
        return mockMvc.perform(post("/api/v1/checkout/preview")
                        .with(user("CUSTOMER", customer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"variantIds\":%s,\"couponCodes\":%s}".formatted(ids(variants), json(codes))))
                .andExpect(status().isOk());
    }

    private ResultActions checkout(String key, String total, List<String> codes, VariantSnapshot... variants)
            throws Exception {
        return mockMvc.perform(post("/api/v1/checkout")
                .with(user("CUSTOMER", customer))
                .header(HttpHeaderNames.IDEMPOTENCY_KEY, key)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"variantIds":%s,"couponCodes":%s,"expectedTotal":%s,"recipientName":"Test",
                         "phone":"0812345678","address":"Bangkok","postalCode":"10110"}
                        """.formatted(ids(variants), json(codes), total)));
    }

    private static String ids(VariantSnapshot... variants) {
        return json(Stream.of(variants)
                .map(variant -> variant.variantId().toString())
                .toList());
    }

    private static String json(List<String> values) {
        return values.stream().map(value -> "\"" + value + "\"").collect(Collectors.joining(",", "[", "]"));
    }

    private UUID placed(ResultActions response) throws Exception {
        return UUID.fromString(jsonMapper
                .readTree(response.andReturn().getResponse().getContentAsByteArray())
                .path("id")
                .asString());
    }

    private UUID id(ResultActions response) throws Exception {
        return UUID.fromString(jsonMapper
                .readTree(response.andReturn().getResponse().getContentAsByteArray())
                .path("coupon")
                .path("id")
                .asString());
    }

    private void pay(UUID checkout) {
        send(
                StockReservationDecidedEvent.TOPIC,
                checkout,
                new StockReservationDecidedEvent(checkout, true, Instant.now()));
        awaitStatus(checkout, "PENDING_PAYMENT");
        send(
                PaymentDecidedEvent.TOPIC,
                checkout,
                new PaymentDecidedEvent(checkout, UUID.randomUUID(), true, Instant.now()));
        awaitStatus(checkout, "PAID");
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

    private void awaitStatus(UUID checkout, String expected) {
        await().atMost(TIMEOUT)
                .untilAsserted(() -> assertThat(jdbcClient
                                .sql("SELECT status FROM checkouts WHERE id = :id")
                                .param("id", checkout)
                                .query(String.class)
                                .single())
                        .isEqualTo(expected));
    }

    private ResultActions cancelOrder(UUID order) throws Exception {
        return mockMvc.perform(post("/api/v1/orders/{id}/cancel", order).with(user("CUSTOMER", customer)));
    }

    private UUID orderOf(UUID checkout, VariantSnapshot variant) {
        return jdbcClient
                .sql("SELECT id FROM orders WHERE checkout_id = :id AND shop_id = :shop")
                .param("id", checkout)
                .param("shop", variant.shopId())
                .query(UUID.class)
                .single();
    }

    private static RequestPostProcessor user(String role, String sub) {
        return jwt().authorities(new SimpleGrantedAuthority("ROLE_" + role)).jwt(builder -> builder.subject(sub));
    }
}
