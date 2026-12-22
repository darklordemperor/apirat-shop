package com.apirat.shop.catalog;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.apirat.shop.contracts.events.EventEnvelope;
import com.apirat.shop.contracts.events.ProductStockChangedEvent;
import com.apirat.shop.contracts.events.SellerApprovedEvent;
import com.apirat.shop.contracts.events.UserBlockedEvent;
import com.apirat.shop.contracts.events.VariantCreatedEvent;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.serialization.StringDeserializer;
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
import org.testcontainers.kafka.KafkaContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest
@AutoConfigureMockMvc
@Import(CatalogServiceTestConfiguration.class)
class ProductCatalogIntegrationTest {

    private static final String ELECTRONICS = "0193f000-0000-7000-8000-000000000001";
    private static final Duration TIMEOUT = Duration.ofSeconds(30);

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private JdbcClient jdbcClient;
    @Autowired
    private KafkaTemplate<String, String> kafkaTemplate;
    @Autowired
    private KafkaContainer kafka;
    @Autowired
    private JsonMapper jsonMapper;

    private record Seller(UUID userId, String sub, UUID shopId) {
    }

    @Test
    void sellerPublishesProductAndCustomerSeesIt() throws Exception {
        Seller seller = approvedSeller();
        JsonNode created = create(seller, keyboard("Keyboard " + seller.shopId(), 0));
        String slug = created.path("slug").asString();

        mockMvc.perform(get("/api/v1/products/{slug}", slug))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", not(containsString("no-store"))))
                .andExpect(jsonPath("$.optionGroups[0].name").value("Color"))
                .andExpect(jsonPath("$.optionGroups[0].values[1]").value("White"))
                .andExpect(jsonPath("$.variants.length()").value(2))
                .andExpect(jsonPath("$.shop.id").value(seller.shopId().toString()))
                .andExpect(jsonPath("$.shop.phone").doesNotExist());
        mockMvc.perform(get("/api/v1/products/{id}", created.path("id").asString())).andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/products").param("shopId", seller.shopId().toString())
                        .param("category", "electronics").param("q", "keyb").param("sort", "PRICE_ASC"))
                .andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].minPrice").value(1990.0))
                .andExpect(jsonPath("$.items[0].maxPrice").value(2490.0));
        // LIKE wildcards in the search text are literal characters
        mockMvc.perform(get("/api/v1/products").param("shopId", seller.shopId().toString()).param("q", "%"))
                .andExpect(jsonPath("$.totalItems").value(0));

        String variantId = created.path("variants").get(0).path("id").asString();
        assertThat(awaitRecord(VariantCreatedEvent.TOPIC, variantId)).contains(seller.sub());
    }

    @Test
    void editKeepsVariantIdentityAndRejectsStaleVersion() throws Exception {
        Seller seller = approvedSeller();
        JsonNode created = create(seller, keyboard("Board", 0));
        String id = created.path("id").asString();
        String blackId = created.path("variants").get(0).path("id").asString();
        String whiteId = created.path("variants").get(1).path("id").asString();

        // Swap the two SKUs: must not trip the unique index
        String swapped = """
                {"version":%d,"product":{"name":"Board v2","description":"d","categoryId":"%s",
                 "optionGroups":[{"name":"Color","values":["Black","White"]}],
                 "variants":[{"sku":"KB-W","price":10,"optionValues":["Black"]},
                             {"sku":"KB-B","price":20,"optionValues":["White"]}]}}
                """;
        update(seller, id, swapped.formatted(0, ELECTRONICS))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.version").value(1))
                .andExpect(jsonPath("$.variants[0].id").value(blackId))
                .andExpect(jsonPath("$.variants[0].sku").value("KB-W"))
                .andExpect(jsonPath("$.variants[1].id").value(whiteId));
        update(seller, id, swapped.formatted(0, ELECTRONICS)).andExpect(status().isConflict());

        // Dropping all options retires both variants and creates one default variant
        update(seller, id, """
                {"version":1,"product":{"name":"Board v3","description":"d","categoryId":"%s",
                 "optionGroups":[],"variants":[{"sku":"KB-B","price":15,"optionValues":[]}]}}
                """.formatted(ELECTRONICS))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.variants.length()").value(1))
                .andExpect(jsonPath("$.optionGroups").isEmpty());
        assertThat(jdbcClient.sql("SELECT count(*) FROM product_variants WHERE product_id = CAST(:id AS UUID)")
                .param("id", id).query(Long.class).single()).isEqualTo(3);
    }

    @Test
    void listingSortsByTheCurrentLowestPriceAndPages() throws Exception {
        Seller seller = approvedSeller();
        String cheap = create(seller, keyboard("Cheap", 1)).path("id").asString();
        create(seller, keyboard("Same price", 2));
        String edited = create(seller, keyboard("Edited", 3)).path("id").asString();
        String price = """
                {"version":%d,"product":{"name":"Edited","description":"d","categoryId":"%s","optionGroups":[],
                 "variants":[{"sku":"E","price":%s,"optionValues":[]}]}}
                """;

        update(seller, edited, price.formatted(0, ELECTRONICS, "5000")).andExpect(status().isOk());
        list(seller, "PRICE_DESC", 0).andExpect(jsonPath("$.items[0].id").value(edited))
                .andExpect(jsonPath("$.items[0].minPrice").value(5000.0))
                .andExpect(jsonPath("$.items[0].maxPrice").value(5000.0))
                .andExpect(jsonPath("$.items[0].variantCount").value(1));
        list(seller, "PRICE_ASC", 2).andExpect(jsonPath("$.items[0].id").value(edited))
                .andExpect(jsonPath("$.totalItems").value(3));

        update(seller, edited, price.formatted(1, ELECTRONICS, "10.50")).andExpect(status().isOk());
        list(seller, "PRICE_ASC", 0).andExpect(jsonPath("$.items[0].id").value(edited))
                .andExpect(jsonPath("$.items[0].minPrice").value(10.5));
        list(seller, "NEWEST", 2).andExpect(jsonPath("$.items[0].id").value(cheap));
        list(seller, "NEWEST", 3).andExpect(jsonPath("$.items").isEmpty());
    }

    @Test
    void soldOutProductsComeLastInEveryOrderAndOldNewsIsIgnored() throws Exception {
        Seller seller = approvedSeller();
        String available = create(seller, keyboard("Available", 1)).path("id").asString();
        String soldOut = create(seller, keyboard("Newer but sold out", 2)).path("id").asString();
        list(seller, "NEWEST", 0).andExpect(jsonPath("$.items[0].id").value(soldOut));

        Instant now = Instant.now();
        publishStock(available, true, now);
        publishStock(available, false, now.minusSeconds(5));
        for (String sort : List.of("NEWEST", "PRICE_ASC", "PRICE_DESC")) {
            await().atMost(TIMEOUT).untilAsserted(() ->
                    list(seller, sort, 0).andExpect(jsonPath("$.items[0].id").value(available)));
            list(seller, sort, 1).andExpect(jsonPath("$.items[0].id").value(soldOut));
        }
        // Sellers look for what they added last
        mockMvc.perform(get("/api/v1/seller/products").with(asSeller(seller)))
                .andExpect(jsonPath("$.items[0].id").value(soldOut));
    }

    @Test
    void aSellerEditKeepsThePicture() throws Exception {
        Seller seller = approvedSeller();
        String id = create(seller, keyboard("Pictured", 0)).path("id").asString();
        list(seller, "NEWEST", 0).andExpect(jsonPath("$.items[0].imageUrl").isEmpty());
        jdbcClient.sql("UPDATE products SET image_url = '/product-images/a.webp' WHERE id = CAST(:id AS UUID)")
                .param("id", id).update();

        update(seller, id, "{\"version\":0,\"product\":%s}".formatted(keyboard("Renamed", 0))).andExpect(status().isOk());
        list(seller, "NEWEST", 0).andExpect(jsonPath("$.items[0].name").value("Renamed"))
                .andExpect(jsonPath("$.items[0].imageUrl").value("/product-images/a.webp"));
        mockMvc.perform(get("/api/v1/products/{id}", id))
                .andExpect(jsonPath("$.imageUrl").value("/product-images/a.webp"));
    }

    @Test
    void searchFindsProductAndShopNames() throws Exception {
        Seller seller = approvedSeller();
        create(seller, keyboard("คีย์บอร์ดไร้สาย", 1));
        create(seller, keyboard("Other", 2));
        jdbcClient.sql("UPDATE shops SET name = 'ร้านอุปกรณ์' WHERE id = :id").param("id", seller.shopId()).update();

        assertFound(seller, "บอร์ด", 1);
        assertFound(seller, "OTHER", 1);
        assertFound(seller, "อุปกรณ์", 2);
        assertFound(seller, "ไม่มี", 0);
    }

    @Test
    void internalLookupDescribesVariantsAndMarksUnsellableOnes() throws Exception {
        Seller seller = approvedSeller();
        JsonNode created = create(seller, keyboard("Lookup", 0));
        String variantId = created.path("variants").get(0).path("id").asString();

        mockMvc.perform(get("/internal/v1/variants").param("ids", variantId)).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/internal/v1/variants").param("ids", variantId, UUID.randomUUID().toString()).with(jwt()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].optionLabel").value("Color: Black"))
                .andExpect(jsonPath("$[0].price").value(1990.0))
                .andExpect(jsonPath("$[0].sellerKeycloakSub").value(seller.sub()))
                .andExpect(jsonPath("$[0].mall").value(false))
                .andExpect(jsonPath("$[0].sellable").value(true));

        blockProduct(created.path("id").asString(), true);
        mockMvc.perform(get("/internal/v1/variants").param("ids", variantId).with(jwt()))
                .andExpect(jsonPath("$[0].sellable").value(false));
    }

    @Test
    void sellerReplacesThePictureOfAProduct() throws Exception {
        Seller seller = approvedSeller();
        JsonNode created = create(seller, keyboard("Pictured", 0));
        String id = created.path("id").asString();
        String variantId = created.path("variants").get(0).path("id").asString();
        byte[] jpeg = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 1, 2, 3};

        uploadPicture(approvedSeller(), id, jpeg).andExpect(status().isNotFound());
        uploadPicture(seller, id, "<svg onload='alert(1)'/>".getBytes()).andExpect(status().isBadRequest());
        byte[] tooLarge = Arrays.copyOf(jpeg, 1024 * 1024 + 1);
        uploadPicture(seller, id, tooLarge).andExpect(status().isBadRequest());

        // The declared type is image/png, but the content decides
        String first = pictureUrl(uploadPicture(seller, id, jpeg));
        mockMvc.perform(get(first)).andExpect(status().isOk())
                .andExpect(header().string("Content-Type", "image/jpeg"))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(header().string("Cache-Control", containsString("immutable")))
                .andExpect(content().bytes(jpeg));
        mockMvc.perform(get("/internal/v1/variants").param("ids", variantId).with(jwt()))
                .andExpect(jsonPath("$[0].imageUrl").value(first));

        String latest = first;
        for (int i = 0; i < 5; i++) {
            latest = pictureUrl(uploadPicture(seller, id, jpeg));
        }
        mockMvc.perform(get("/api/v1/products/{id}", id)).andExpect(jsonPath("$.imageUrl").value(latest));
        mockMvc.perform(get(first)).andExpect(status().isNotFound());
        // The version did not change, so a form that was open meanwhile can still be saved
        update(seller, id, "{\"version\":0,\"product\":" + keyboard("Pictured", 0) + "}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.imageUrl").value(latest));

        mockMvc.perform(delete("/api/v1/seller/products/{id}/picture", id).with(asSeller(seller)))
                .andExpect(status().isNoContent());
        mockMvc.perform(get("/api/v1/products/{id}", id)).andExpect(jsonPath("$.imageUrl").isEmpty());
        mockMvc.perform(get(latest)).andExpect(status().isOk());
        blockProduct(id, true);
        mockMvc.perform(get(latest)).andExpect(status().isNotFound());
    }

    @Test
    void anOptionValueCanHaveItsOwnPicture() throws Exception {
        Seller seller = approvedSeller();
        JsonNode created = create(seller, keyboard("Colors", 0));
        String id = created.path("id").asString();
        String black = created.path("variants").get(0).path("id").asString();
        String white = created.path("variants").get(1).path("id").asString();
        byte[] jpeg = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 1, 2, 3};
        String main = pictureUrl(uploadPicture(seller, id, jpeg));

        uploadOptionPicture(approvedSeller(), id, "Black", jpeg).andExpect(status().isNotFound());
        uploadOptionPicture(seller, id, "Green", jpeg).andExpect(status().isNotFound());
        String first = pictureUrl(uploadOptionPicture(seller, id, "White", jpeg));
        String blackUrl = pictureUrl(uploadOptionPicture(seller, id, "Black", jpeg));
        String latest = first;
        for (int i = 0; i < 6; i++) {
            latest = pictureUrl(uploadOptionPicture(seller, id, "White", jpeg));
        }
        // Old ones go, but never one that is still shown, however old it is
        mockMvc.perform(get(first)).andExpect(status().isNotFound());
        for (String shown : List.of(main, blackUrl, latest)) {
            mockMvc.perform(get(shown)).andExpect(status().isOk());
        }
        mockMvc.perform(get("/api/v1/products/{id}", id))
                .andExpect(jsonPath("$.imageUrl").value(main))
                .andExpect(jsonPath("$.optionImageUrls.Black").value(blackUrl))
                .andExpect(jsonPath("$.optionImageUrls.White").value(latest));
        expectVariantPicture(white, latest);

        mockMvc.perform(delete("/api/v1/seller/products/{id}/option-picture", id).param("value", "White")
                .with(asSeller(seller))).andExpect(status().isNoContent());
        expectVariantPicture(white, main);
        expectVariantPicture(black, blackUrl);

        // A value that is gone takes its picture with it
        update(seller, id, "{\"version\":0,\"product\":%s}".formatted(
                keyboard("Colors", 0).replace("Black", "Gray"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.optionImageUrls").isEmpty());
        mockMvc.perform(get("/api/v1/products/{id}", id)).andExpect(jsonPath("$.optionImageUrls").isEmpty());
    }

    private void expectVariantPicture(String variantId, String url) throws Exception {
        mockMvc.perform(get("/internal/v1/variants").param("ids", variantId).with(jwt()))
                .andExpect(jsonPath("$[0].imageUrl").value(url));
    }

    private ResultActions uploadOptionPicture(Seller seller, String id, String value, byte[] content)
            throws Exception {
        return mockMvc.perform(put("/api/v1/seller/products/{id}/option-picture", id).queryParam("value", value)
                .with(asSeller(seller)).contentType(MediaType.IMAGE_PNG).content(content));
    }

    private ResultActions uploadPicture(Seller seller, String id, byte[] content) throws Exception {
        return mockMvc.perform(put("/api/v1/seller/products/{id}/picture", id).with(asSeller(seller))
                .contentType(MediaType.IMAGE_PNG).content(content));
    }

    private String pictureUrl(ResultActions upload) throws Exception {
        return jsonMapper.readTree(upload.andExpect(status().isOk())
                .andReturn().getResponse().getContentAsByteArray()).path("imageUrl").asString();
    }

    @Test
    void validationAndOwnershipAreEnforced() throws Exception {
        Seller owner = approvedSeller();
        Seller other = approvedSeller();
        String id = create(owner, keyboard("Mine", 0)).path("id").asString();

        mockMvc.perform(get("/api/v1/seller/products/{id}", id).with(asSeller(other))).andExpect(status().isNotFound());
        update(other, id, "{\"version\":0,\"product\":" + keyboard("Stolen", 0) + "}").andExpect(status().isNotFound());
        mockMvc.perform(delete("/api/v1/seller/products/{id}", id).with(asSeller(other)))
                .andExpect(status().isNotFound());

        // SKUs are unique per shop, not globally
        post(owner, keyboard("Duplicate SKU", 0)).andExpect(status().isConflict());
        post(other, keyboard("Same SKU, other shop", 0)).andExpect(status().isCreated());

        post(owner, "{\"name\":\"\",\"optionGroups\":[],\"variants\":[{\"sku\":\"X\",\"price\":-1,\"optionValues\":[]}]}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.name").exists())
                .andExpect(jsonPath("$.errors['variants[0].price']").exists());
        post(owner, keyboard("Bad option", 9).replace("[\"Black\"]", "[\"Green\"]"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.title").value("Invalid Product"));
        post(owner, keyboard("Bad category", 8).replace(ELECTRONICS, UUID.randomUUID().toString()))
                .andExpect(status().isBadRequest());

        // A bad query parameter on a public endpoint is a 400, not a login challenge
        mockMvc.perform(get("/api/v1/products").param("page", "abc")).andExpect(status().isBadRequest());
    }

    @Test
    void sellerUpdatesShippingFee() throws Exception {
        Seller seller = approvedSeller();
        mockMvc.perform(patch("/api/v1/seller/shop").with(asSeller(seller))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"shippingFee\":45.50}"))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/shops/{id}", seller.shopId()))
                .andExpect(jsonPath("$.shippingFee").value(45.5));
        mockMvc.perform(patch("/api/v1/seller/shop").with(asSeller(seller))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"shippingFee\":-1}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void adminBlocksUnblocksAndDeletesProduct() throws Exception {
        Seller seller = approvedSeller();
        JsonNode created = create(seller, keyboard("Moderated", 0));
        String id = created.path("id").asString();

        mockMvc.perform(patch("/api/v1/admin/products/{id}/block", id).with(asSeller(seller))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"blocked\":true}"))
                .andExpect(status().isForbidden());

        blockProduct(id, true);
        mockMvc.perform(get("/api/v1/products/{id}", id)).andExpect(status().isNotFound());
        assertPublicCount(seller, 0);
        mockMvc.perform(get("/api/v1/seller/products").with(asSeller(seller)))
                .andExpect(jsonPath("$.items[0].blocked").value(true));

        blockProduct(id, false);
        mockMvc.perform(get("/api/v1/products/{id}", id)).andExpect(status().isOk());

        deleteAsAdmin(id, " ").andExpect(status().isBadRequest());
        deleteAsAdmin(id, "Fake brand").andExpect(status().isNoContent());
        deleteAsAdmin(id, "Fake brand").andExpect(status().isNotFound());
        assertThat(jdbcClient.sql("""
                        SELECT action || ':' || target_name || ':' || COALESCE(reason, 'null') FROM admin_actions
                        WHERE target_id = CAST(:id AS UUID) ORDER BY created_at
                        """)
                .param("id", id).query(String.class).list())
                .containsExactly("PRODUCT_BLOCKED:Moderated:Under review", "PRODUCT_UNBLOCKED:Moderated:null",
                        "PRODUCT_DELETED:Moderated:Fake brand");
        mockMvc.perform(get("/api/v1/admin/actions/catalog-service").param("size", "100").with(asAdmin()))
                .andExpect(jsonPath("$.items[?(@.targetId=='%s')].action".formatted(id)).value(hasItem("PRODUCT_DELETED")));
        mockMvc.perform(get("/api/v1/seller/products/{id}", id).with(asSeller(seller)))
                .andExpect(status().isNotFound());
        // Soft delete keeps the row and frees the SKUs
        assertThat(jdbcClient.sql("SELECT count(*) FROM products WHERE id = CAST(:id AS UUID)")
                .param("id", id).query(Long.class).single()).isEqualTo(1);
        create(seller, keyboard("Replacement", 0));
    }

    @Test
    void blockingSellerHidesShopAndStaleEventsAreIgnored() throws Exception {
        Seller seller = approvedSeller();
        String id = create(seller, keyboard("Hidden", 0)).path("id").asString();
        Instant blockedAt = Instant.now();

        publishBlock(seller, true, blockedAt);
        await().atMost(TIMEOUT).untilAsserted(() -> assertPublicCount(seller, 0));
        mockMvc.perform(get("/api/v1/products/{id}", id)).andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/shops/{id}", seller.shopId())).andExpect(status().isNotFound());
        post(seller, keyboard("While blocked", 5)).andExpect(status().isForbidden());

        // An older unblock delivered late must not undo the block; the newer one must
        UUID staleEvent = publishBlock(seller, false, blockedAt.minusSeconds(60));
        await().atMost(TIMEOUT).until(() -> isProcessed(staleEvent));
        assertPublicCount(seller, 0);

        publishBlock(seller, false, blockedAt.plusSeconds(60));
        await().atMost(TIMEOUT).untilAsserted(() -> assertPublicCount(seller, 1));
    }

    @Test
    void blockReceivedBeforeApprovalStillApplies() {
        Seller seller = newSeller();
        UUID blockEvent = publishBlock(seller, true, Instant.now());
        await().atMost(TIMEOUT).until(() -> isProcessed(blockEvent));

        publishApproval(seller, UUID.randomUUID());
        await().atMost(TIMEOUT).untilAsserted(() -> assertThat(
                jdbcClient.sql("SELECT seller_blocked FROM shops WHERE id = :id")
                        .param("id", seller.shopId()).query(Boolean.class).optional()).contains(true));
    }

    @Test
    void duplicateEventIsAppliedOnceAndMalformedEventWaitsForAnAdmin() throws Exception {
        Seller seller = newSeller();
        UUID eventId = UUID.randomUUID();
        publishApproval(seller, eventId);
        publishApproval(seller, eventId);

        String marker = "not-json-" + UUID.randomUUID();
        kafkaTemplate.send(SellerApprovedEvent.TOPIC, seller.userId().toString(), marker);
        assertThat(awaitRecord(SellerApprovedEvent.TOPIC + "-dlt", marker)).isEqualTo(marker);

        String deadLetters = "/api/v1/admin/dead-letters/catalog-service";
        String id = await().atMost(TIMEOUT).until(() -> jdbcClient.sql(
                        "SELECT CAST(id AS TEXT) FROM dead_letters WHERE payload = :payload")
                .param("payload", marker).query(String.class).optional(), Optional::isPresent).orElseThrow();
        mockMvc.perform(get(deadLetters).with(asSeller(seller))).andExpect(status().isForbidden());
        mockMvc.perform(get(deadLetters).with(asAdmin()))
                .andExpect(jsonPath("$[?(@.id == '" + id + "')].topic").value(SellerApprovedEvent.TOPIC))
                .andExpect(jsonPath("$[?(@.id == '" + id + "')].error").value(hasItem(containsString("StreamReadException"))));
        decide("replay", id).andExpect(status().isNoContent());
        // Still not JSON, so it comes back as a new dead letter
        await().atMost(TIMEOUT).until(() -> deadLetterStatuses(marker).equals(List.of("PENDING", "REPLAYED")));
        decide("discard", id).andExpect(status().isNotFound());

        // Consumers may have forgotten the ids of old events
        String second = jdbcClient.sql("""
                        UPDATE dead_letters SET failed_at = now() - interval '15 days'
                        WHERE status = 'PENDING' AND payload = :payload RETURNING CAST(id AS TEXT)
                        """)
                .param("payload", marker).query(String.class).single();
        decide("replay", second).andExpect(status().isConflict());
        decide("discard", second).andExpect(status().isNoContent());
        assertThat(deadLetterStatuses(marker)).containsExactly("DISCARDED", "REPLAYED");

        // Same key, same partition: the listener moved past the poison message
        Seller next = new Seller(seller.userId(), seller.sub(), seller.shopId());
        UUID blockEvent = publishBlock(next, true, Instant.now());
        await().atMost(TIMEOUT).until(() -> isProcessed(blockEvent));
        assertThat(jdbcClient.sql("SELECT count(*) FROM shops WHERE owner_user_id = :id")
                .param("id", seller.userId()).query(Long.class).single()).isEqualTo(1);
    }

    @Test
    void customersFilterByPriceAndMall() throws Exception {
        Seller seller = approvedSeller();
        create(seller, keyboard("Priced 1990 and 2490", 1));

        assertMatches(seller, 1, "minPrice", "1990", "maxPrice", "1990");
        assertMatches(seller, 1, "minPrice", "2000");
        assertMatches(seller, 1, "maxPrice", "2000.50");
        assertMatches(seller, 0, "maxPrice", "1989.99");
        assertMatches(seller, 0, "minPrice", "2490.01");
        // No variant costs that much, although the range of the product contains it
        assertMatches(seller, 0, "minPrice", "2000", "maxPrice", "2400");
        for (String wrong : new String[] {"-1", "1.234", "1E+999999", "abc"}) {
            mockMvc.perform(get("/api/v1/products").param("minPrice", wrong)).andExpect(status().isBadRequest());
        }

        assertMatches(seller, 0, "mall", "true");
        jdbcClient.sql("UPDATE shops SET is_mall = TRUE WHERE id = :id").param("id", seller.shopId()).update();
        assertMatches(seller, 1, "mall", "true");
    }

    private void assertMatches(Seller seller, int expected, String... filters) throws Exception {
        var request = get("/api/v1/products").param("shopId", seller.shopId().toString());
        for (int i = 0; i < filters.length; i += 2) {
            request.param(filters[i], filters[i + 1]);
        }
        mockMvc.perform(request).andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(expected));
    }

    @Test
    void sitemapListsOnlyWhatCustomersCanOpen() throws Exception {
        Seller seller = approvedSeller();
        JsonNode visible = create(seller, keyboard("Visible", 1));
        JsonNode blocked = create(seller, keyboard("Blocked", 2));
        blockProduct(blocked.path("id").asString(), true);

        mockMvc.perform(get("/api/v1/products/sitemap"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.products[*].slug").value(hasItem(visible.path("slug").asString())))
                .andExpect(jsonPath("$.products[*].slug").value(not(hasItem(blocked.path("slug").asString()))))
                .andExpect(jsonPath("$.shops[*].id").value(hasItem(seller.shopId().toString())));

        jdbcClient.sql("UPDATE shops SET seller_blocked = TRUE WHERE id = :id").param("id", seller.shopId()).update();
        mockMvc.perform(get("/api/v1/products/sitemap"))
                .andExpect(jsonPath("$.products[*].slug").value(not(hasItem(visible.path("slug").asString()))))
                .andExpect(jsonPath("$.shops[*].id").value(not(hasItem(seller.shopId().toString()))));
    }

    @Test
    void sellerRenamesTheShopUnlessItIsInTheMall() throws Exception {
        Seller seller = approvedSeller();
        renameShop(seller, " New name ", "New text")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("New name"));
        mockMvc.perform(get("/api/v1/shops/{id}", seller.shopId()))
                .andExpect(jsonPath("$.name").value("New name"))
                .andExpect(jsonPath("$.description").value("New text"));
        renameShop(seller, " ", "Text").andExpect(status().isBadRequest());
        renameShop(newSeller(), "Name", "Text").andExpect(status().isNotFound());

        jdbcClient.sql("UPDATE shops SET is_mall = TRUE WHERE id = :id").param("id", seller.shopId()).update();
        renameShop(seller, "Other brand", "Text").andExpect(status().isConflict());
        renameShop(seller, "New name", "Text of the Mall shop").andExpect(status().isOk());

        jdbcClient.sql("UPDATE shops SET seller_blocked = TRUE WHERE id = :id").param("id", seller.shopId()).update();
        renameShop(seller, "New name", "Text").andExpect(status().isForbidden());
    }

    private ResultActions renameShop(Seller seller, String name, String description) throws Exception {
        return mockMvc.perform(put("/api/v1/seller/shop/profile").with(asSeller(seller))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"%s\",\"description\":\"%s\"}".formatted(name, description)));
    }

    private ResultActions decide(String decision, String id) throws Exception {
        return mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                .post("/api/v1/admin/dead-letters/catalog-service/{id}/{decision}", id, decision).with(asAdmin()));
    }

    private List<String> deadLetterStatuses(String payload) {
        return jdbcClient.sql("SELECT status FROM dead_letters WHERE payload = :payload ORDER BY status")
                .param("payload", payload).query(String.class).list();
    }

    private static Seller newSeller() {
        return new Seller(UUID.randomUUID(), "sub-" + UUID.randomUUID(), UUID.randomUUID());
    }

    private Seller approvedSeller() {
        Seller seller = newSeller();
        publishApproval(seller, UUID.randomUUID());
        await().atMost(TIMEOUT).untilAsserted(() ->
                mockMvc.perform(get("/api/v1/shops/{id}", seller.shopId())).andExpect(status().isOk()));
        return seller;
    }

    private void publishApproval(Seller seller, UUID eventId) {
        Instant now = Instant.now();
        send(SellerApprovedEvent.TOPIC, seller, new EventEnvelope<>(eventId, SellerApprovedEvent.TOPIC, 1, now, null,
                new SellerApprovedEvent(seller.userId(), seller.sub(), seller.shopId(), "Shop", "Desc",
                        "0812345678", "Bangkok", now)));
    }

    private UUID publishBlock(Seller seller, boolean blocked, Instant changedAt) {
        UUID eventId = UUID.randomUUID();
        send(UserBlockedEvent.TOPIC, seller, new EventEnvelope<>(eventId, UserBlockedEvent.TOPIC, 1, changedAt, null,
                new UserBlockedEvent(seller.userId(), seller.sub(), blocked, changedAt)));
        return eventId;
    }

    private void publishStock(String productId, boolean inStock, Instant changedAt) {
        UUID eventId = UUID.randomUUID();
        kafkaTemplate.send(ProductStockChangedEvent.TOPIC, productId, jsonMapper.writeValueAsString(
                new EventEnvelope<>(eventId, ProductStockChangedEvent.TOPIC, 1, changedAt, null,
                        new ProductStockChangedEvent(UUID.fromString(productId), inStock, changedAt)))).join();
        await().atMost(TIMEOUT).until(() -> isProcessed(eventId));
    }

    private void send(String topic, Seller seller, Object envelope) {
        kafkaTemplate.send(topic, seller.userId().toString(), jsonMapper.writeValueAsString(envelope)).join();
    }

    private boolean isProcessed(UUID eventId) {
        return jdbcClient.sql("SELECT count(*) FROM processed_events WHERE event_id = :id")
                .param("id", eventId).query(Long.class).single() == 1;
    }

    private void assertPublicCount(Seller seller, int expected) throws Exception {
        mockMvc.perform(get("/api/v1/products").param("shopId", seller.shopId().toString()))
                .andExpect(jsonPath("$.totalItems").value(expected));
    }

    private ResultActions list(Seller seller, String sort, int page) throws Exception {
        return mockMvc.perform(get("/api/v1/products").param("shopId", seller.shopId().toString())
                .param("sort", sort).param("size", "1").param("page", String.valueOf(page)));
    }

    private void assertFound(Seller seller, String text, int expected) throws Exception {
        mockMvc.perform(get("/api/v1/products").param("shopId", seller.shopId().toString()).param("q", text))
                .andExpect(jsonPath("$.totalItems").value(expected));
    }

    private ResultActions deleteAsAdmin(String id, String reason) throws Exception {
        return mockMvc.perform(delete("/api/v1/admin/products/{id}", id).with(asAdmin())
                .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"%s\"}".formatted(reason)));
    }

    private void blockProduct(String id, boolean blocked) throws Exception {
        mockMvc.perform(patch("/api/v1/admin/products/{id}/block", id).with(asAdmin())
                        .contentType(MediaType.APPLICATION_JSON).content(
                                blocked ? "{\"blocked\":true,\"reason\":\"Under review\"}" : "{\"blocked\":false}"))
                .andExpect(status().isNoContent());
    }

    private JsonNode create(Seller seller, String body) throws Exception {
        return jsonMapper.readTree(post(seller, body)
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsByteArray());
    }

    private ResultActions post(Seller seller, String body) throws Exception {
        return mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                .post("/api/v1/seller/products").with(asSeller(seller))
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private ResultActions update(Seller seller, String id, String body) throws Exception {
        return mockMvc.perform(put("/api/v1/seller/products/{id}", id).with(asSeller(seller))
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private String awaitRecord(String topic, String text) {
        Map<String, Object> config = Map.of(
                ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, kafka.getBootstrapServers(),
                ConsumerConfig.GROUP_ID_CONFIG, "test-" + UUID.randomUUID(),
                ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");
        try (var consumer = new KafkaConsumer<>(config, new StringDeserializer(), new StringDeserializer())) {
            consumer.subscribe(List.of(topic));
            long deadline = System.nanoTime() + TIMEOUT.toNanos();
            while (System.nanoTime() < deadline) {
                for (var consumed : consumer.poll(Duration.ofMillis(500))) {
                    if (consumed.value().contains(text)) {
                        return consumed.value();
                    }
                }
            }
        }
        throw new AssertionError("No record containing " + text + " on " + topic);
    }

    private static String keyboard(String name, int skuSuffix) {
        String suffix = skuSuffix == 0 ? "" : "-" + skuSuffix;
        return """
                {"name":"%s","description":"Hot-swappable","categoryId":"%s",
                 "optionGroups":[{"name":"Color","values":["Black","White"]}],
                 "variants":[{"sku":"KB-B%s","price":1990,"optionValues":["Black"]},
                             {"sku":"KB-W%s","price":2490.00,"optionValues":["White"]}]}
                """.formatted(name, ELECTRONICS, suffix, suffix);
    }

    private static RequestPostProcessor asSeller(Seller seller) {
        return jwt().authorities(new SimpleGrantedAuthority("ROLE_SELLER"))
                .jwt(builder -> builder.subject(seller.sub()));
    }

    private static RequestPostProcessor asAdmin() {
        return jwt().authorities(new SimpleGrantedAuthority("ROLE_ADMIN"));
    }
}
