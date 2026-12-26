package com.apirat.shop.catalog;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.greaterThan;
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

import com.apirat.shop.catalog.application.port.VariantLookup;
import com.apirat.shop.catalog.application.usecase.ApplySalesUseCase;
import com.apirat.shop.catalog.application.usecase.AutoReplyUseCase;
import com.apirat.shop.catalog.application.usecase.ManageSellerCatalogUseCase;
import com.apirat.shop.catalog.application.usecase.RemindOfReviewsUseCase;
import com.apirat.shop.catalog.domain.model.Carrier;
import com.apirat.shop.catalog.domain.model.Holiday;
import com.apirat.shop.catalog.domain.model.PictureFile;
import com.apirat.shop.catalog.domain.model.Review;
import com.apirat.shop.catalog.domain.model.StoredPicture;
import com.apirat.shop.catalog.infrastructure.storage.S3PictureStorage;
import com.apirat.shop.contracts.ContractSamples;
import com.apirat.shop.contracts.events.AccountDeletedEvent;
import com.apirat.shop.contracts.events.ChatMessageSentEvent;
import com.apirat.shop.contracts.events.EventEnvelope;
import com.apirat.shop.contracts.events.OrderChangedEvent;
import com.apirat.shop.contracts.events.ProductNewsEvent;
import com.apirat.shop.contracts.events.ProductStockChangedEvent;
import com.apirat.shop.contracts.events.SaleUnitsClaimedEvent;
import com.apirat.shop.contracts.events.SellerApprovedEvent;
import com.apirat.shop.contracts.events.ShopStaffChangedEvent;
import com.apirat.shop.contracts.events.StockLowEvent;
import com.apirat.shop.contracts.events.UserBlockedEvent;
import com.apirat.shop.contracts.events.VariantCreatedEvent;
import com.apirat.shop.contracts.security.ShopPermission;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
import javax.imageio.ImageIO;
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
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.ResultMatcher;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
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

    @Autowired
    private AutoReplyUseCase autoReplies;

    @Autowired
    private ApplySalesUseCase sales;

    @Autowired
    private ManageSellerCatalogUseCase catalog;

    @Autowired
    private RemindOfReviewsUseCase reminders;

    @Autowired
    private S3PictureStorage storage;

    private record Seller(UUID userId, String sub, UUID shopId) {}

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
        mockMvc.perform(get("/api/v1/products/{id}", created.path("id").asString()))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/products")
                        .param("shopId", seller.shopId().toString())
                        .param("category", "electronics")
                        .param("q", "keyb")
                        .param("sort", "PRICE_ASC"))
                .andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].minPrice").value(1990.0))
                .andExpect(jsonPath("$.items[0].maxPrice").value(2490.0));
        // LIKE wildcards in the search text are literal characters
        mockMvc.perform(get("/api/v1/products")
                        .param("shopId", seller.shopId().toString())
                        .param("q", "%"))
                .andExpect(jsonPath("$.totalItems").value(0));

        String variantId = created.path("variants").get(0).path("id").asString();
        assertThat(awaitRecord(VariantCreatedEvent.TOPIC, variantId)).contains(seller.sub());
    }

    @Test
    void largeResultsAreCountedOnceForAllPages() throws Exception {
        Seller seller = approvedSeller();
        String mark = "Zl" + seller.shopId().toString().substring(0, 6);
        String copy = """
                INSERT INTO products (id, shop_id, category_id, slug, name, description, created_at, updated_at, min_price)
                SELECT gen_random_uuid(), shop_id, category_id, slug || '-copy-' || n, name || ' ' || n, description, created_at,
                       updated_at, min_price
                FROM products, generate_series(CAST(:from AS INT), CAST(:to AS INT)) n
                WHERE shop_id = :shop AND slug NOT LIKE '%-copy-%' AND name = :name
                """;
        create(seller, keyboard(mark, 0));
        jdbcClient
                .sql(copy)
                .param("shop", seller.shopId())
                .param("name", mark)
                .param("from", 1)
                .param("to", 999)
                .update();
        search(seller, mark).andExpect(jsonPath("$.totalItems").value(1_000));
        jdbcClient
                .sql(copy)
                .param("shop", seller.shopId())
                .param("name", mark)
                .param("from", 1_000)
                .param("to", 1_001)
                .update();
        search(seller, mark).andExpect(jsonPath("$.totalItems").value(1_002));

        jdbcClient
                .sql("UPDATE products SET deleted_at = now() WHERE shop_id = :shop AND name = :name")
                .param("shop", seller.shopId())
                .param("name", mark + " 7")
                .update();
        search(seller, mark).andExpect(jsonPath("$.totalItems").value(1_002));
        // Nobody else's tests should find them
        jdbcClient
                .sql("UPDATE products SET deleted_at = now() WHERE shop_id = :shop")
                .param("shop", seller.shopId())
                .update();
    }

    @Test
    void searchFindsWordsInAnyOrderAndForgivesMistakes() throws Exception {
        Seller seller = approvedSeller();
        String mark = "Zq" + seller.shopId().toString().substring(0, 6);
        create(seller, keyboard(mark + " Mechanical Keyboard", 0));
        create(seller, keyboard("Wrist rest for " + mark + " keyboard", 0).replace("KB-", "WR-"));
        search(seller, "keyboard " + mark)
                .andExpect(jsonPath("$.totalItems").value(2))
                .andExpect(jsonPath("$.approximate").value(false));
        // The one that starts with the text comes first, although the other is newer
        search(seller, mark).andExpect(jsonPath("$.items[0].name").value(mark + " Mechanical Keyboard"));
        search(seller, mark + " electronics-shoes")
                .andExpect(jsonPath("$.approximate").value(true));
        search(seller, "mechnical keybord")
                .andExpect(jsonPath("$.approximate").value(true))
                .andExpect(jsonPath("$.items[0].name").value(mark + " Mechanical Keyboard"));
        search(seller, "xyz").andExpect(jsonPath("$.totalItems").value(0));

        mockMvc.perform(get("/api/v1/products/suggestions").param("q", mark))
                .andExpect(jsonPath("$.products.length()").value(2))
                .andExpect(jsonPath("$.products[0].slug").isNotEmpty());
        mockMvc.perform(get("/api/v1/products/suggestions").param("q", " ")).andExpect(status().isBadRequest());
    }

    private ResultActions search(Seller seller, String text) throws Exception {
        return mockMvc.perform(get("/api/v1/products")
                        .param("shopId", seller.shopId().toString())
                        .param("q", text))
                .andExpect(status().isOk());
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
        assertThat(jdbcClient
                        .sql("SELECT count(*) FROM product_variants WHERE product_id = CAST(:id AS UUID)")
                        .param("id", id)
                        .query(Long.class)
                        .single())
                .isEqualTo(3);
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
        list(seller, "PRICE_DESC", 0)
                .andExpect(jsonPath("$.items[0].id").value(edited))
                .andExpect(jsonPath("$.items[0].minPrice").value(5000.0))
                .andExpect(jsonPath("$.items[0].maxPrice").value(5000.0))
                .andExpect(jsonPath("$.items[0].variantCount").value(1));
        list(seller, "PRICE_ASC", 2)
                .andExpect(jsonPath("$.items[0].id").value(edited))
                .andExpect(jsonPath("$.totalItems").value(3));

        update(seller, edited, price.formatted(1, ELECTRONICS, "10.50")).andExpect(status().isOk());
        list(seller, "PRICE_ASC", 0)
                .andExpect(jsonPath("$.items[0].id").value(edited))
                .andExpect(jsonPath("$.items[0].minPrice").value(10.5));
        list(seller, "NEWEST", 2).andExpect(jsonPath("$.items[0].id").value(cheap));
        list(seller, "NEWEST", 3).andExpect(jsonPath("$.items").isEmpty());
    }

    @Test
    void soldOutProductsComeLastInEveryOrderAndOldNewsIsIgnored() throws Exception {
        Seller seller = approvedSeller();
        String available = create(seller, keyboard("Available", 1)).path("id").asString();
        String soldOut =
                create(seller, keyboard("Newer but sold out", 2)).path("id").asString();
        list(seller, "NEWEST", 0).andExpect(jsonPath("$.items[0].id").value(soldOut));

        Instant now = Instant.now();
        publishStock(available, true, now);
        publishStock(available, false, now.minusSeconds(5));
        for (String sort : List.of("NEWEST", "PRICE_ASC", "PRICE_DESC")) {
            await().atMost(TIMEOUT)
                    .untilAsserted(() -> list(seller, sort, 0)
                            .andExpect(jsonPath("$.items[0].id").value(available)));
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
        jdbcClient
                .sql("UPDATE products SET image_url = '/product-images/a.webp' WHERE id = CAST(:id AS UUID)")
                .param("id", id)
                .update();

        update(seller, id, "{\"version\":0,\"product\":%s}".formatted(keyboard("Renamed", 0)))
                .andExpect(status().isOk());
        list(seller, "NEWEST", 0)
                .andExpect(jsonPath("$.items[0].name").value("Renamed"))
                .andExpect(jsonPath("$.items[0].imageUrl").value("/product-images/a.webp"));
        mockMvc.perform(get("/api/v1/products/{id}", id))
                .andExpect(jsonPath("$.imageUrl").value("/product-images/a.webp"));
    }

    @Test
    void searchFindsProductAndShopNames() throws Exception {
        Seller seller = approvedSeller();
        create(seller, keyboard("คีย์บอร์ดไร้สาย", 1));
        create(seller, keyboard("Other", 2));
        jdbcClient
                .sql("UPDATE shops SET name = 'ร้านอุปกรณ์' WHERE id = :id")
                .param("id", seller.shopId())
                .update();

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
        mockMvc.perform(get("/internal/v1/variants")
                        .param("ids", variantId, UUID.randomUUID().toString())
                        .with(jwt()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].optionLabel").value("Color: Black"))
                .andExpect(jsonPath("$[0].price").value(1990.0))
                .andExpect(jsonPath("$[0].sellerKeycloakSub").value(seller.sub()))
                .andExpect(jsonPath("$[0].mall").value(false))
                .andExpect(jsonPath("$[0].sellable").value(true))
                .andDo(result -> ContractSamples.assertAnswers(
                        "http/catalog-variants", result.getResponse().getContentAsString()));
        ContractSamples.assertSends("http/catalog-variants", VariantLookup.VariantSnapshot[].class);
        String carriers = ContractSamples.read("http/catalog-variants");
        assertThat(Carrier.values())
                .as("Each one is known to order-service")
                .allSatisfy(carrier -> assertThat(carriers).contains('"' + carrier.name() + '"'));
        mockMvc.perform(get("/api/v1/seller/shop").with(asSeller(seller)))
                .andDo(result -> ContractSamples.assertAnswers(
                        "http/catalog-own-shop", result.getResponse().getContentAsString()));
        mockMvc.perform(get("/api/v1/seller/products/variants")
                        .param("ids", variantId)
                        .with(asSeller(seller)))
                .andExpect(jsonPath("$[0].productName").value("Lookup"))
                .andExpect(jsonPath("$[0].optionLabel").value("Color: Black"));
        mockMvc.perform(get("/api/v1/seller/products/variants")
                        .param("ids", variantId)
                        .with(asSeller(approvedSeller())))
                .andExpect(jsonPath("$").isEmpty());

        blockProduct(created.path("id").asString(), true);
        mockMvc.perform(get("/internal/v1/variants").param("ids", variantId).with(jwt()))
                .andExpect(jsonPath("$[0].sellable").value(false));
        mockMvc.perform(get("/api/v1/seller/products/variants")
                        .param("ids", variantId)
                        .with(asSeller(seller)))
                .andExpect(jsonPath("$").isEmpty());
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
        mockMvc.perform(get(first))
                .andExpect(status().isOk())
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
        mockMvc.perform(get("/api/v1/products/{id}", id))
                .andExpect(jsonPath("$.imageUrl").value(latest));
        mockMvc.perform(get(first)).andExpect(status().isNotFound());
        // The version did not change, so a form that was open meanwhile can still be saved
        update(seller, id, "{\"version\":0,\"product\":" + keyboard("Pictured", 0) + "}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.imageUrl").value(latest));

        mockMvc.perform(delete("/api/v1/seller/products/{id}/picture", id).with(asSeller(seller)))
                .andExpect(status().isNoContent());
        mockMvc.perform(get("/api/v1/products/{id}", id))
                .andExpect(jsonPath("$.imageUrl").isEmpty());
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

        mockMvc.perform(delete("/api/v1/seller/products/{id}/option-picture", id)
                        .param("value", "White")
                        .with(asSeller(seller)))
                .andExpect(status().isNoContent());
        expectVariantPicture(white, main);
        expectVariantPicture(black, blackUrl);

        // A value that is gone takes its picture with it
        update(
                        seller,
                        id,
                        "{\"version\":0,\"product\":%s}"
                                .formatted(keyboard("Colors", 0).replace("Black", "Gray")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.optionImageUrls").isEmpty());
        mockMvc.perform(get("/api/v1/products/{id}", id))
                .andExpect(jsonPath("$.optionImageUrls").isEmpty());
    }

    private void expectVariantPicture(String variantId, String url) throws Exception {
        mockMvc.perform(get("/internal/v1/variants").param("ids", variantId).with(jwt()))
                .andExpect(jsonPath("$[0].imageUrl").value(url));
    }

    private ResultActions uploadOptionPicture(Seller seller, String id, String value, byte[] content) throws Exception {
        return mockMvc.perform(put("/api/v1/seller/products/{id}/option-picture", id)
                .queryParam("value", value)
                .with(asSeller(seller))
                .contentType(MediaType.IMAGE_PNG)
                .content(content));
    }

    private ResultActions uploadPicture(Seller seller, String id, byte[] content) throws Exception {
        return mockMvc.perform(put("/api/v1/seller/products/{id}/picture", id)
                .with(asSeller(seller))
                .contentType(MediaType.IMAGE_PNG)
                .content(content));
    }

    private String pictureUrl(ResultActions upload) throws Exception {
        return pictureUrl(upload, status().isOk());
    }

    private String pictureUrl(ResultActions upload, ResultMatcher expected) throws Exception {
        return jsonMapper
                .readTree(upload.andExpect(expected).andReturn().getResponse().getContentAsByteArray())
                .path("imageUrl")
                .asString();
    }

    @Test
    void aProductHasMorePicturesInTheOrderInWhichTheyWereAdded() throws Exception {
        Seller seller = approvedSeller();
        String id = create(seller, keyboard("Gallery", 0)).path("id").asString();
        byte[] picture = picture(1000, 900);
        String first = null;
        String last = null;
        for (int i = 0; i < 8; i++) {
            last = pictureUrl(addPicture(seller, id, picture), status().isCreated());
            first = first == null ? last : first;
        }
        addPicture(seller, id, picture).andExpect(status().isConflict());
        addPicture(approvedSeller(), id, picture).andExpect(status().isNotFound());
        addPicture(seller, id, "<svg/>".getBytes()).andExpect(status().isBadRequest());

        // Never deleted to make room for new main pictures
        for (int i = 0; i < 6; i++) {
            uploadPicture(seller, id, picture).andExpect(status().isOk());
        }
        mockMvc.perform(get("/api/v1/products/{id}", id))
                .andExpect(jsonPath("$.moreImageUrls.length()").value(8))
                .andExpect(jsonPath("$.moreImageUrls[0]").value(first))
                .andExpect(jsonPath("$.moreImageUrls[7]").value(last));

        String address =
                "/api/v1/seller/products/%s/pictures/%s".formatted(id, first.substring(first.lastIndexOf('/') + 1));
        mockMvc.perform(delete(address).with(asSeller(approvedSeller()))).andExpect(status().isNotFound());
        mockMvc.perform(delete(address).with(asSeller(seller))).andExpect(status().isNoContent());
        mockMvc.perform(delete(address).with(asSeller(seller))).andExpect(status().isNotFound());
        mockMvc.perform(get(first)).andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/seller/products/{id}", id).with(asSeller(seller)))
                .andExpect(jsonPath("$.moreImageUrls.length()").value(7));
    }

    @Test
    void listsGetASmallCopyOfAPicture() throws Exception {
        Seller seller = approvedSeller();
        String id = create(seller, keyboard("Small", 0)).path("id").asString();

        String url = pictureUrl(uploadPicture(seller, id, picture(1000, 900)));
        BufferedImage small = ImageIO.read(new ByteArrayInputStream(mockMvc.perform(get(url).param("size", "small"))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", "image/jpeg"))
                .andReturn()
                .getResponse()
                .getContentAsByteArray()));
        assertThat(small.getHeight()).isEqualTo(400);
        assertThat(small.getWidth()).isEqualTo(444);
        mockMvc.perform(get(url)).andExpect(header().string("Content-Type", "image/png"));

        // Without a copy the original is sent
        byte[] broken = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 1, 2, 3};
        for (byte[] original : List.of(broken, picture(300, 300))) {
            mockMvc.perform(get(pictureUrl(uploadPicture(seller, id, original))).param("size", "small"))
                    .andExpect(status().isOk())
                    .andExpect(content().bytes(original));
        }
    }

    @Test
    void filesThatNothingUsesAreDeleted() throws Exception {
        Seller seller = approvedSeller();
        String id = create(seller, keyboard("Stored", 0)).path("id").asString();
        String kept = pictureId(pictureUrl(addPicture(seller, id, picture(1000, 900)), status().isCreated()));
        String removed = pictureId(pictureUrl(addPicture(seller, id, picture(1000, 900)), status().isCreated()));
        assertThat(storage.read(UUID.fromString(removed), true)).isPresent();
        StoredPicture neverUsed = storage.save(PictureFile.check(picture(10, 10)), false);

        mockMvc.perform(delete("/api/v1/seller/products/{id}/pictures/{picture}", id, removed)
                        .with(asSeller(seller)))
                .andExpect(status().isNoContent());
        jdbcClient
                .sql("UPDATE unused_pictures SET delete_after = now() - interval '1 second' WHERE picture_id = :id")
                .param("id", neverUsed.id())
                .update();
        storage.deleteUnused();

        assertThat(storage.read(UUID.fromString(removed), false)).isEmpty();
        assertThat(storage.read(UUID.fromString(removed), true)).isEmpty();
        assertThat(storage.read(neverUsed.id(), false)).isEmpty();
        assertThat(storage.read(UUID.fromString(kept), true)).isPresent();
    }

    @Test
    void picturesMoveOutOfTheDatabase() throws Exception {
        Seller seller = approvedSeller();
        String id = create(seller, keyboard("Moved", 0)).path("id").asString();
        UUID pictureId = UUID.randomUUID();
        byte[] original = picture(20, 20);
        byte[] small = {1, 2, 3};
        jdbcClient
                .sql("""
                        INSERT INTO product_pictures
                            (id, product_id, content_type, content, small_content, has_small, created_at)
                        VALUES (:id, :productId, 'image/png', :content, :small, TRUE, now())
                        """)
                .param("id", pictureId)
                .param("productId", UUID.fromString(id))
                .param("content", original)
                .param("small", small)
                .update();
        String url = "/api/v1/products/pictures/" + pictureId;

        for (boolean moved : new boolean[] {false, true}) {
            mockMvc.perform(get(url))
                    .andExpect(status().isOk())
                    .andExpect(header().string("Content-Type", "image/png"))
                    .andExpect(content().bytes(original));
            mockMvc.perform(get(url).param("size", "small"))
                    .andExpect(header().string("Content-Type", "image/jpeg"))
                    .andExpect(content().bytes(small));
            if (!moved) {
                while (storage.moveOneFromDatabase()) {
                    // One after the other
                }
            }
        }
        assertThat(jdbcClient
                        .sql("SELECT count(*) FROM product_pictures WHERE content IS NOT NULL")
                        .query(Long.class)
                        .single())
                .isZero();
    }

    @Test
    void onlyTheTwoSidesOfAChatSeeItsPictures() throws Exception {
        Seller seller = approvedSeller();
        String customer = "customer-" + UUID.randomUUID();
        String ofCustomer = "/api/v1/conversations/" + seller.shopId();
        byte[] picture = picture(30, 20);
        sendPicture(ofCustomer, asCustomer(customer), picture).andExpect(status().isNoContent());
        sendPicture(ofCustomer, asCustomer(customer), "<svg/>".getBytes()).andExpect(status().isBadRequest());

        JsonNode message = body(get(ofCustomer + "/messages").with(asCustomer(customer)))
                .path("messages")
                .path(0);
        assertThat(message.path("text").asString()).isEmpty();
        String pictureId = message.path("pictureId").asString();
        JsonNode summary = body(get("/api/v1/seller/conversations").with(asSeller(seller)))
                .path("items")
                .path(0);
        String ofShop = "/api/v1/seller/conversations/" + summary.path("id").asString();
        mockMvc.perform(get(ofCustomer + "/pictures/" + pictureId).with(asCustomer(customer)))
                .andExpect(header().string("Cache-Control", containsString("private")))
                .andExpect(content().bytes(picture));
        mockMvc.perform(get(ofShop + "/pictures/" + pictureId).with(asSeller(seller)))
                .andExpect(content().bytes(picture));
        mockMvc.perform(get(ofCustomer + "/pictures/" + pictureId).with(asCustomer("somebody")))
                .andExpect(status().isNotFound());
        mockMvc.perform(get(ofShop + "/pictures/" + pictureId).with(asSeller(approvedSeller())))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/products/pictures/" + pictureId)).andExpect(status().isNotFound());
        sendPicture(ofShop, asSeller(seller), picture).andExpect(status().isNoContent());

        UUID eventId = UUID.randomUUID();
        send(
                AccountDeletedEvent.TOPIC,
                seller,
                new EventEnvelope<>(
                        eventId,
                        AccountDeletedEvent.TOPIC,
                        1,
                        Instant.now(),
                        null,
                        new AccountDeletedEvent(UUID.randomUUID(), customer, Instant.now())));
        await().atMost(TIMEOUT).until(() -> isProcessed(eventId));
        storage.deleteUnused();
        assertThat(storage.read(UUID.fromString(pictureId), false)).isEmpty();
    }

    private ResultActions sendPicture(String chat, RequestPostProcessor user, byte[] picture) throws Exception {
        return mockMvc.perform(
                org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post(chat + "/pictures")
                        .with(user)
                        .contentType(MediaType.IMAGE_PNG)
                        .content(picture));
    }

    private static String pictureId(String url) {
        return url.substring(url.lastIndexOf('/') + 1);
    }

    private static byte[] picture(int width, int height) throws IOException {
        ByteArrayOutputStream file = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB), "png", file);
        return file.toByteArray();
    }

    private ResultActions addPicture(Seller seller, String id, byte[] content) throws Exception {
        return mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post(
                        "/api/v1/seller/products/{id}/pictures", id)
                .with(asSeller(seller))
                .contentType(MediaType.IMAGE_PNG)
                .content(content));
    }

    @Test
    void sellerHidesAProductForAWhile() throws Exception {
        Seller seller = approvedSeller();
        JsonNode created = create(seller, keyboard("Seasonal", 0));
        String id = created.path("id").asString();
        String variantId = created.path("variants").get(0).path("id").asString();
        String picture = pictureUrl(uploadPicture(seller, id, picture(10, 10)));

        hide(approvedSeller(), id, "true").andExpect(status().isNotFound());
        hide(seller, id, "null").andExpect(status().isBadRequest());
        hide(seller, id, "true").andExpect(status().isNoContent());
        assertPublicCount(seller, 0);
        mockMvc.perform(get("/api/v1/products/{id}", id)).andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/products/sitemap"))
                .andExpect(jsonPath("$.products[*].slug")
                        .value(not(hasItem(created.path("slug").asString()))));
        mockMvc.perform(get("/internal/v1/variants").param("ids", variantId).with(jwt()))
                .andExpect(jsonPath("$[0].sellable").value(false));
        // Orders still show it, and the seller still works on it
        mockMvc.perform(get(picture)).andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/seller/products").with(asSeller(seller)))
                .andExpect(jsonPath("$.items[0].hidden").value(true))
                .andExpect(jsonPath("$.items[0].blocked").value(false));
        update(seller, id, "{\"version\":0,\"product\":" + keyboard("Seasonal", 0) + "}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.hidden").value(true));

        // Only an admin takes back a block of an admin
        blockProduct(id, true);
        hide(seller, id, "false").andExpect(status().isNoContent());
        assertPublicCount(seller, 0);
        blockProduct(id, false);
        assertPublicCount(seller, 1);
    }

    private ResultActions hide(Seller seller, String id, String hidden) throws Exception {
        return mockMvc.perform(put("/api/v1/seller/products/{id}/hidden", id)
                .with(asSeller(seller))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"hidden\":%s}".formatted(hidden)));
    }

    @Test
    void aDraftComesOnSaleWhenTheSellerSaysSoOrAtItsTime() throws Exception {
        Seller seller = approvedSeller();
        String customer = "follower-" + UUID.randomUUID();
        mockMvc.perform(put("/api/v1/followed-shops/" + seller.shopId()).with(asCustomer(customer)))
                .andExpect(status().isNoContent());
        String unfinished =
                keyboard("Unfinished", 0).replaceFirst("\"description\":\"[^\"]*\"", "\"description\":\"\"");
        post(seller, unfinished)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.type").value(containsString("description-missing")));

        JsonNode draft = createDraft(seller, unfinished);
        String id = draft.path("id").asString();
        assertThat(draft.path("draft").asBoolean()).isTrue();
        assertPublicCount(seller, 0);
        assertThat(news(id)).isEmpty();
        hide(seller, id, "false").andExpect(jsonPath("$.type").value(containsString("description-missing")));
        Instant now = Instant.now();
        schedule(seller, id, now.plusSeconds(3600))
                .andExpect(jsonPath("$.type").value(containsString("description-missing")));
        update(seller, id, "{\"version\":0,\"product\":" + keyboard("Finished", 0) + "}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.draft").value(true));

        schedule(seller, id, now.minusSeconds(1))
                .andExpect(jsonPath("$.type").value(containsString("publish-time-invalid")));
        schedule(seller, id, now.plusSeconds(3600)).andExpect(status().isNoContent());
        mockMvc.perform(get("/api/v1/seller/products").with(asSeller(seller)))
                .andExpect(jsonPath("$.items[0].draft").value(true))
                .andExpect(jsonPath("$.items[0].publishAt").isNotEmpty());
        // Whatever comes on sale by itself has to stay complete
        update(seller, id, "{\"version\":1,\"product\":" + unfinished + "}").andExpect(status().isBadRequest());
        catalog.publishDue();
        assertPublicCount(seller, 0);

        jdbcClient.sql("""
                        UPDATE products SET publish_at = now() - INTERVAL '1 second', created_at = now() - INTERVAL '9 days'
                         WHERE id = CAST(:id AS UUID)
                        """).param("id", id).update();
        // The job may have been faster
        catalog.publishDue();
        assertPublicCount(seller, 1);
        assertThat(news(id)).containsExactly("NEW_PRODUCT:" + customer);
        mockMvc.perform(get("/api/v1/seller/products/{id}", id).with(asSeller(seller)))
                .andExpect(jsonPath("$.draft").value(false))
                .andExpect(jsonPath("$.hidden").value(false))
                .andExpect(jsonPath("$.publishAt").isEmpty());
        assertThat(jdbcClient
                        .sql("SELECT created_at > now() - INTERVAL '1 day' FROM products WHERE id = CAST(:id AS UUID)")
                        .param("id", id)
                        .query(Boolean.class)
                        .single())
                .isTrue();
    }

    private ResultActions schedule(Seller seller, String id, Instant publishAt) throws Exception {
        return hide(seller, id, "true,\"publishAt\":\"%s\"".formatted(publishAt));
    }

    private JsonNode createDraft(Seller seller, String body) throws Exception {
        return jsonMapper.readTree(
                mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post(
                                        "/api/v1/seller/products")
                                .param("draft", "true")
                                .with(asSeller(seller))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(body))
                        .andExpect(status().isCreated())
                        .andReturn()
                        .getResponse()
                        .getContentAsString());
    }

    @Test
    void pricesOfManyProductsAreChangedAtOnceButEachOnItsOwn() throws Exception {
        Seller seller = approvedSeller();
        JsonNode first = create(seller, keyboard("First", 1));
        JsonNode second = create(seller, keyboard("Second", 2));
        JsonNode foreign = create(approvedSeller(), keyboard("Foreign", 3));
        String url = "/api/v1/seller/products/prices";
        String change = "{\"productId\":\"%s\",\"version\":%d,\"variants\":[{\"id\":\"%s\",\"price\":%s}]}";
        String changes = "["
                + String.join(
                        ",",
                        change.formatted(first.path("id").asString(), 0, firstVariant(first), "1234.50"),
                        change.formatted(second.path("id").asString(), 7, firstVariant(second), "1"),
                        change.formatted(foreign.path("id").asString(), 0, firstVariant(foreign), "1"),
                        change.formatted(second.path("id").asString(), 0, firstVariant(first), "1"))
                + "]";
        mockMvc.perform(put(url).with(asSeller(seller))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(changes))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].code").isEmpty())
                .andExpect(jsonPath("$[1].code").value("product-changed"))
                .andExpect(jsonPath("$[2].code").value("product-changed"))
                .andExpect(jsonPath("$[3].code").value("product-changed"));
        mockMvc.perform(get(url).param("q", "First").with(asSeller(seller)))
                .andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].version").value(1))
                .andExpect(jsonPath("$.items[0].variants[0].id").value(firstVariant(first)))
                .andExpect(jsonPath("$.items[0].variants[0].price").value(1234.5))
                .andExpect(jsonPath("$.items[0].variants[1].price")
                        .value(first.path("variants").get(1).path("price").asDouble()));
    }

    private static String firstVariant(JsonNode product) {
        return product.path("variants").get(0).path("id").asString();
    }

    @Test
    void aShopArrangesItsOwnPage() throws Exception {
        Seller seller = approvedSeller();
        String first = create(seller, keyboard("First", 1)).path("id").asString();
        String second = create(seller, keyboard("Second", 2)).path("id").asString();
        String foreign =
                create(approvedSeller(), keyboard("Foreign", 3)).path("id").asString();
        String url = "/api/v1/shops/" + seller.shopId() + "/front";
        mockMvc.perform(get(url))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.coverUrl").isEmpty())
                .andExpect(jsonPath("$.featured").isEmpty());

        String groups = """
                {"featuredProductIds":["%s","%s"],"groups":[
                  {"name":"New","productIds":["%s"]},{"name":"Later","productIds":[]}]}
                """;
        arrange(seller, groups.formatted(second, foreign, first)).andExpect(status().isNotFound());
        arrange(seller, groups.formatted(second, first, first).replace("Later", "new"))
                .andExpect(jsonPath("$.type").value(containsString("group-duplicate")));
        JsonNode saved = jsonMapper.readTree(arrange(seller, groups.formatted(second, first, first))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString());
        String group = saved.path("groups").get(0).path("id").asString();
        mockMvc.perform(get(url))
                .andExpect(jsonPath("$.featured[*].id", contains(second, first)))
                .andExpect(jsonPath("$.groups.length()").value(1))
                .andExpect(jsonPath("$.groups[0].products").value(1));
        assertMatches(seller, 1, "group", group);
        assertMatches(seller, 0, "group", UUID.randomUUID().toString());
        // The group keeps its address, and what cannot be bought is not shown
        arrange(
                        seller,
                        groups.formatted(second, first, first)
                                .replace("{\"name\":\"New\"", "{\"id\":\"" + group + "\",\"name\":\"Newest\""))
                .andExpect(jsonPath("$.groups[0].id").value(group))
                .andExpect(jsonPath("$.products.length()").value(2));
        hide(seller, first, "true").andExpect(status().isNoContent());
        mockMvc.perform(get(url))
                .andExpect(jsonPath("$.featured[*].id", contains(second)))
                .andExpect(jsonPath("$.groups").isEmpty());

        String old = uploadCover(seller);
        String cover = uploadCover(seller);
        mockMvc.perform(get(old)).andExpect(status().isNotFound());
        mockMvc.perform(get(cover)).andExpect(status().isOk());
        mockMvc.perform(get(url)).andExpect(jsonPath("$.coverUrl").value(cover));
        mockMvc.perform(delete("/api/v1/seller/shop/front/cover").with(asSeller(seller)))
                .andExpect(status().isNoContent());
        mockMvc.perform(get(cover)).andExpect(status().isNotFound());
    }

    private ResultActions arrange(Seller seller, String body) throws Exception {
        return mockMvc.perform(put("/api/v1/seller/shop/front")
                .with(asSeller(seller))
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }

    private String uploadCover(Seller seller) throws Exception {
        return jsonMapper
                .readTree(mockMvc.perform(put("/api/v1/seller/shop/front/cover")
                                .with(asSeller(seller))
                                .contentType(MediaType.IMAGE_PNG)
                                .content(picture(30, 10)))
                        .andExpect(status().isOk())
                        .andReturn()
                        .getResponse()
                        .getContentAsString())
                .path("imageUrl")
                .asString();
    }

    @Test
    void aShopKeepsAnswersForItsChats() throws Exception {
        Seller seller = approvedSeller();
        String url = "/api/v1/seller/conversations/quick-replies";
        mockMvc.perform(get(url).with(asSeller(seller)))
                .andExpect(jsonPath("$.texts").isEmpty());
        mockMvc.perform(put(url).with(asSeller(seller))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"texts\":[\" Sent within a day \",\"Thank you, bye\",\"Sent within a day\"]}"))
                .andExpect(status().isNoContent());
        mockMvc.perform(get(url).with(asSeller(seller)))
                .andExpect(jsonPath("$.texts", contains("Sent within a day", "Thank you, bye")));
        mockMvc.perform(put(url).with(asSeller(seller))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"texts\":[\" \"]}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get(url).with(asCustomer("someone"))).andExpect(status().isForbidden());
    }

    @Test
    void salePricesCountEverywhereWhileTheSaleRuns() throws Exception {
        Seller seller = approvedSeller();
        create(seller, keyboard("Regular", 1));
        Instant now = Instant.now();
        JsonNode created = create(seller, onSale(2, "1500", now.minusSeconds(60), now.plusSeconds(3600)));
        String id = created.path("id").asString();
        String black = created.path("variants").get(0).path("id").asString();

        mockMvc.perform(get("/api/v1/products/{id}", id))
                .andExpect(jsonPath("$.variants[0].price").value(1500.0))
                .andExpect(jsonPath("$.variants[0].regularPrice").value(1990.0))
                .andExpect(jsonPath("$.variants[1].price").value(2490.0))
                .andExpect(jsonPath("$.variants[1].regularPrice").isEmpty())
                .andExpect(jsonPath("$.sale.endsAt").isNotEmpty());
        expectVariantPrice(black, 1500.0, 1990.0);
        list(seller, "PRICE_ASC", 0)
                .andExpect(jsonPath("$.items[0].id").value(id))
                .andExpect(jsonPath("$.items[0].onSale").value(true))
                .andExpect(jsonPath("$.items[0].minPrice").value(1500.0))
                .andExpect(jsonPath("$.items[0].regularMinPrice").value(1990.0));
        list(seller, "PRICE_ASC", 1).andExpect(jsonPath("$.items[0].onSale").value(false));
        assertMatches(seller, 1, "maxPrice", "1500");
        assertMatches(seller, 1, "minPrice", "1400", "maxPrice", "1600");
        // The seller edits what was entered
        mockMvc.perform(get("/api/v1/seller/products/{id}", id).with(asSeller(seller)))
                .andExpect(jsonPath("$.variants[0].price").value(1990.0))
                .andExpect(jsonPath("$.variants[0].salePrice").value(1500.0))
                .andExpect(jsonPath("$.sale.startsAt").isNotEmpty());

        moveSale(id, "-2 hours", "-1 minute");
        expectVariantPrice(black, 1990.0, null);
        mockMvc.perform(get("/api/v1/products/{id}", id))
                .andExpect(jsonPath("$.sale").isEmpty());
        sales.applyStartedAndEndedSales();
        assertMatches(seller, 0, "maxPrice", "1500");
        moveSale(id, "-1 minute", "1 hour");
        sales.applyStartedAndEndedSales();
        assertMatches(seller, 1, "maxPrice", "1500");
        expectVariantPrice(black, 1500.0, 1990.0);

        // An edit without a sale ends it
        update(seller, id, "{\"version\":0,\"product\":%s}".formatted(keyboard("On sale", 2)))
                .andExpect(status().isOk());
        expectVariantPrice(black, 1990.0, null);
        assertMatches(seller, 0, "maxPrice", "1500");
        post(seller, onSale(3, "1990", now, now.plusSeconds(60))).andExpect(status().isBadRequest());
        post(seller, onSale(3, "1500", now, now)).andExpect(status().isBadRequest());
    }

    @Test
    void staffChangeTheProductsOfTheShopTheyWorkFor() throws Exception {
        Seller seller = approvedSeller();
        String person = "person-" + UUID.randomUUID();
        kafkaTemplate
                .send(
                        ShopStaffChangedEvent.TOPIC,
                        person,
                        jsonMapper.writeValueAsString(new EventEnvelope<>(
                                UUID.randomUUID(),
                                ShopStaffChangedEvent.TOPIC,
                                1,
                                Instant.now(),
                                null,
                                new ShopStaffChangedEvent(
                                        person, seller.sub(), Set.of(ShopPermission.PRODUCTS), Instant.now()))))
                .join();
        await().atMost(TIMEOUT)
                .untilAsserted(() -> mockMvc.perform(get("/api/v1/seller/shop").with(asCustomer(person)))
                        .andExpect(jsonPath("$.id").value(seller.shopId().toString())));
        mockMvc.perform(MockMvcRequestBuilders.post("/api/v1/seller/products")
                        .with(asCustomer(person))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(keyboard("By staff", 1)))
                .andExpect(status().isCreated());
        list(seller, "NEWEST", 0).andExpect(jsonPath("$.items[0].name").value("By staff"));

        // Not theirs: the shop itself, and chats without the permission
        mockMvc.perform(put("/api/v1/seller/shop/profile")
                        .with(asCustomer(person))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Mine\",\"description\":\"x\"}"))
                .andExpect(status().isForbidden());
        for (String url : List.of(
                "/api/v1/seller/conversations", "/api/v1/seller/reviews", "/api/v1/seller/shop/mall-application")) {
            mockMvc.perform(get(url).with(asCustomer(person))).andExpect(status().isForbidden());
        }
        // Elsewhere they stay who they are
        mockMvc.perform(get("/api/v1/my-data/catalog-service").with(asCustomer(person)))
                .andExpect(jsonPath("$.reviews").isEmpty());
    }

    @Test
    void aLimitedSaleEndsWithItsLastUnit() throws Exception {
        Seller seller = approvedSeller();
        Instant now = Instant.now().truncatedTo(ChronoUnit.MICROS);
        String product = onSale(1, "1500", now.minusSeconds(60), now.plusSeconds(3600))
                .replaceFirst("\"startsAt\"", "\"quantity\":10,\"perCustomer\":2,\"startsAt\"");
        JsonNode created = create(seller, product);
        String id = created.path("id").asString();
        String black = created.path("variants").get(0).path("id").asString();
        mockMvc.perform(get("/internal/v1/variants").param("ids", black).with(jwt()))
                .andExpect(jsonPath("$[0].saleLimit.quantity").value(10))
                .andExpect(jsonPath("$[0].saleLimit.perCustomer").value(2));

        publishClaims(id, now.minusSeconds(60), 7, 2);
        publishClaims(id, now.minusSeconds(60), 9, 1); // Late
        publishClaims(id, now.minusSeconds(999), 10, 5); // Of an earlier sale
        mockMvc.perform(get("/api/v1/products/{id}", id))
                .andExpect(jsonPath("$.sale.left").value(3));
        assertMatches(seller, 1, "flash", "true");
        // An edit keeps what is taken
        update(seller, id, "{\"version\":0,\"product\":%s}".formatted(product.replace("On sale", "Still on sale")))
                .andExpect(jsonPath("$.sale.claimed").value(7));
        mockMvc.perform(get("/api/v1/products")
                        .param("shopId", seller.shopId().toString())
                        .param("flash", "true"))
                .andExpect(jsonPath("$.items[0].sale.left").value(3));

        publishClaims(id, now.minusSeconds(60), 10, 3);
        expectVariantPrice(black, 1990.0, null);
        mockMvc.perform(get("/api/v1/products/{id}", id))
                .andExpect(jsonPath("$.sale").isEmpty());
        assertMatches(seller, 0, "flash", "true");
        sales.applyStartedAndEndedSales();
        assertMatches(seller, 0, "maxPrice", "1500");
        // A cancelled order gives a unit back
        publishClaims(id, now.minusSeconds(60), 9, 4);
        expectVariantPrice(black, 1500.0, 1990.0);
    }

    private void publishClaims(String productId, Instant saleStartsAt, int claimed, long revision) {
        UUID eventId = UUID.randomUUID();
        kafkaTemplate
                .send(
                        SaleUnitsClaimedEvent.TOPIC,
                        productId,
                        jsonMapper.writeValueAsString(new EventEnvelope<>(
                                eventId,
                                SaleUnitsClaimedEvent.TOPIC,
                                1,
                                Instant.now(),
                                null,
                                new SaleUnitsClaimedEvent(
                                        UUID.fromString(productId), saleStartsAt, claimed, revision))))
                .join();
        await().atMost(TIMEOUT).until(() -> isProcessed(eventId));
    }

    private static String onSale(int skuSuffix, String salePrice, Instant from, Instant to) {
        return keyboard("On sale", skuSuffix)
                .replace("\"price\":1990,", "\"price\":1990,\"salePrice\":%s,".formatted(salePrice))
                .replaceFirst("\\{", "{\"sale\":{\"startsAt\":\"%s\",\"endsAt\":\"%s\"},".formatted(from, to));
    }

    private void moveSale(String id, String start, String end) {
        jdbcClient
                .sql("""
                        UPDATE products SET sale_starts_at = now() + CAST(:start AS INTERVAL),
                                            sale_ends_at = now() + CAST(:end AS INTERVAL)
                        WHERE id = CAST(:id AS UUID)
                        """)
                .param("start", start)
                .param("end", end)
                .param("id", id)
                .update();
    }

    private void expectVariantPrice(String variantId, Double price, Double regularPrice) throws Exception {
        mockMvc.perform(get("/internal/v1/variants").param("ids", variantId).with(jwt()))
                .andExpect(jsonPath("$[0].price").value(price))
                .andExpect(jsonPath("$[0].regularPrice").value(regularPrice));
    }

    @Test
    void validationAndOwnershipAreEnforced() throws Exception {
        Seller owner = approvedSeller();
        Seller other = approvedSeller();
        String id = create(owner, keyboard("Mine", 0)).path("id").asString();

        mockMvc.perform(get("/api/v1/seller/products/{id}", id).with(asSeller(other)))
                .andExpect(status().isNotFound());
        update(other, id, "{\"version\":0,\"product\":" + keyboard("Stolen", 0) + "}")
                .andExpect(status().isNotFound());
        mockMvc.perform(delete("/api/v1/seller/products/{id}", id).with(asSeller(other)))
                .andExpect(status().isNotFound());

        // SKUs are unique per shop, not globally
        post(owner, keyboard("Duplicate SKU", 0)).andExpect(status().isConflict());
        post(other, keyboard("Same SKU, other shop", 0)).andExpect(status().isCreated());

        post(
                        owner,
                        "{\"name\":\"\",\"optionGroups\":[],\"variants\":[{\"sku\":\"X\",\"price\":-1,\"optionValues\":[]}]}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.name").exists())
                .andExpect(jsonPath("$.errors['variants[0].price']").exists());
        post(owner, keyboard("Bad option", 9).replace("[\"Black\"]", "[\"Green\"]"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.title").value("Invalid Product"));
        post(
                        owner,
                        keyboard("Bad category", 8)
                                .replace(ELECTRONICS, UUID.randomUUID().toString()))
                .andExpect(status().isBadRequest());

        // A bad query parameter on a public endpoint is a 400, not a login challenge
        mockMvc.perform(get("/api/v1/products").param("page", "abc")).andExpect(status().isBadRequest());
    }

    @Test
    void sellerSaysHowOrdersAreSent() throws Exception {
        Seller seller = approvedSeller();
        String post = shippingOption("THAILAND_POST", "45.50");
        updateShipping(seller, "[%s]".formatted(post), "null").andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/shops/{id}", seller.shopId()))
                .andExpect(jsonPath("$.shippingOptions[0].baseFee").value(45.5))
                .andExpect(jsonPath("$.freeShippingFrom").isEmpty());
        String flash = shippingOption("FLASH_EXPRESS", "60");
        updateShipping(seller, "[%s,%s]".formatted(post, flash), "500")
                .andExpect(jsonPath("$.freeShippingFrom").value(500.0));

        String product = keyboard("Heavy", 0);
        JsonNode created = create(seller, product.replaceFirst("\\{", "{\"weightGrams\":1200,"));
        assertThat(created.path("weightGrams").asInt()).isEqualTo(1200);
        mockMvc.perform(get("/internal/v1/variants")
                        .with(jwt())
                        .param("ids", created.path("variants").get(0).path("id").asString()))
                .andExpect(jsonPath("$[0].weightGrams").value(1200))
                .andExpect(jsonPath("$[0].shippingOptions[1].carrier").value("FLASH_EXPRESS"))
                .andExpect(jsonPath("$[0].shippingOptions[1].extraKgFee").value(15.0))
                .andExpect(jsonPath("$[0].freeShippingFrom").value(500.0));

        updateShipping(seller, "[%s,%s]".formatted(post, post), "null").andExpect(status().isConflict());
        for (String wrong : List.of("[]", "[%s]".formatted(shippingOption("FLASH_EXPRESS", "-1")))) {
            updateShipping(seller, wrong, "null").andExpect(status().isBadRequest());
        }
        updateShipping(seller, "[%s]".formatted(post), "0").andExpect(status().isBadRequest());
    }

    @Test
    void aShopSellsProductsBeforeItHasThem() throws Exception {
        Seller seller = approvedSeller();
        LocalDate today = LocalDate.now(ZoneId.of("Asia/Bangkok"));
        String shipsOn = today.plusDays(20).toString();
        String product = keyboard("Early", 0);
        for (LocalDate wrong : List.of(today, today.plusDays(181))) {
            mockMvc.perform(MockMvcRequestBuilders.post("/api/v1/seller/products")
                            .with(asSeller(seller))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(preorder(product, wrong.toString())))
                    .andExpect(status().is4xxClientError())
                    .andExpect(jsonPath("$.type").value(containsString("preorder-date-invalid")));
        }

        JsonNode created = create(seller, preorder(product, shipsOn));
        String variant = created.path("variants").get(0).path("id").asString();
        mockMvc.perform(get("/api/v1/products/{slug}", created.path("slug").asString()))
                .andExpect(jsonPath("$.preorderShipsOn").value(shipsOn));
        mockMvc.perform(get("/api/v1/products").param("shopId", seller.shopId().toString()))
                .andExpect(jsonPath("$.items[0].preorderShipsOn").value(shipsOn));
        mockMvc.perform(get("/internal/v1/variants").with(jwt()).param("ids", variant))
                .andExpect(jsonPath("$[0].preorderShipsOn").value(shipsOn));

        String exported = mockMvc.perform(get("/api/v1/seller/products/csv").with(asSeller(seller)))
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);
        assertThat(exported).contains(shipsOn);
        importFile(seller, exported).andExpect(jsonPath("$.unchanged").value(1));
        importFile(seller, exported.replace(shipsOn, "soon"))
                .andExpect(jsonPath("$.errors[0].code").value("preorder-date-invalid"));

        // When the day has come it is a product like any other, and can still be edited
        jdbcClient
                .sql("UPDATE products SET preorder_ships_on = :day WHERE id = :id")
                .param("day", today)
                .param("id", UUID.fromString(created.path("id").asString()))
                .update();
        mockMvc.perform(get("/internal/v1/variants").with(jwt()).param("ids", variant))
                .andExpect(jsonPath("$[0].preorderShipsOn").isEmpty());
        mockMvc.perform(put("/api/v1/seller/products/{id}", created.path("id").asString())
                        .with(asSeller(seller))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"version\":0,\"product\":%s}".formatted(preorder(product, today.toString()))))
                .andExpect(status().isOk());
    }

    private static String preorder(String product, String shipsOn) {
        return product.replaceFirst("\\{", "{\"preorderShipsOn\":\"%s\",".formatted(shipsOn));
    }

    private ResultActions updateShipping(Seller seller, String options, String freeFrom) throws Exception {
        return mockMvc.perform(patch("/api/v1/seller/shop")
                .with(asSeller(seller))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"shippingOptions\":%s,\"freeShippingFrom\":%s}".formatted(options, freeFrom)));
    }

    private static String shippingOption(String carrier, String fee) {
        return """
                {"carrier":"%s","baseFee":%s,"upcountryExtra":10,"remoteExtra":50,"extraKgFee":15}
                """.formatted(carrier, fee);
    }

    @Test
    void adminBlocksUnblocksAndDeletesProduct() throws Exception {
        Seller seller = approvedSeller();
        JsonNode created = create(seller, keyboard("Moderated", 0));
        String id = created.path("id").asString();

        mockMvc.perform(patch("/api/v1/admin/products/{id}/block", id)
                        .with(asSeller(seller))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"blocked\":true}"))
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
                        """).param("id", id).query(String.class).list())
                .containsExactly(
                        "PRODUCT_BLOCKED:Moderated:Under review",
                        "PRODUCT_UNBLOCKED:Moderated:null",
                        "PRODUCT_DELETED:Moderated:Fake brand");
        mockMvc.perform(get("/api/v1/admin/actions/catalog-service")
                        .param("size", "100")
                        .with(asAdmin()))
                .andExpect(jsonPath("$.items[?(@.targetId=='%s')].action".formatted(id))
                        .value(hasItem("PRODUCT_DELETED")));
        mockMvc.perform(get("/api/v1/seller/products/{id}", id).with(asSeller(seller)))
                .andExpect(status().isNotFound());
        // Soft delete keeps the row and frees the SKUs
        assertThat(jdbcClient
                        .sql("SELECT count(*) FROM products WHERE id = CAST(:id AS UUID)")
                        .param("id", id)
                        .query(Long.class)
                        .single())
                .isEqualTo(1);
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
        await().atMost(TIMEOUT)
                .untilAsserted(() -> assertThat(jdbcClient
                                .sql("SELECT seller_blocked FROM shops WHERE id = :id")
                                .param("id", seller.shopId())
                                .query(Boolean.class)
                                .optional())
                        .contains(true));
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
        String id = await().atMost(TIMEOUT)
                .until(
                        () -> jdbcClient
                                .sql("SELECT CAST(id AS TEXT) FROM dead_letters WHERE payload = :payload")
                                .param("payload", marker)
                                .query(String.class)
                                .optional(),
                        Optional::isPresent)
                .orElseThrow();
        mockMvc.perform(get(deadLetters).with(asSeller(seller))).andExpect(status().isForbidden());
        mockMvc.perform(get(deadLetters).with(asAdmin()))
                .andExpect(jsonPath("$[?(@.id == '" + id + "')].topic").value(SellerApprovedEvent.TOPIC))
                .andExpect(jsonPath("$[?(@.id == '" + id + "')].error")
                        .value(hasItem(containsString("StreamReadException"))));
        decide("replay", id).andExpect(status().isNoContent());
        // Still not JSON, so it comes back as a new dead letter
        await().atMost(TIMEOUT).until(() -> deadLetterStatuses(marker).equals(List.of("PENDING", "REPLAYED")));
        decide("discard", id).andExpect(status().isNotFound());

        // Consumers may have forgotten the ids of old events
        String second =
                jdbcClient.sql("""
                        UPDATE dead_letters SET failed_at = now() - interval '15 days'
                        WHERE status = 'PENDING' AND payload = :payload RETURNING CAST(id AS TEXT)
                        """).param("payload", marker).query(String.class).single();
        decide("replay", second).andExpect(status().isConflict());
        decide("discard", second).andExpect(status().isNoContent());
        assertThat(deadLetterStatuses(marker)).containsExactly("DISCARDED", "REPLAYED");

        // Same key, same partition: the listener moved past the poison message
        Seller next = new Seller(seller.userId(), seller.sub(), seller.shopId());
        UUID blockEvent = publishBlock(next, true, Instant.now());
        await().atMost(TIMEOUT).until(() -> isProcessed(blockEvent));
        assertThat(jdbcClient
                        .sql("SELECT count(*) FROM shops WHERE owner_user_id = :id")
                        .param("id", seller.userId())
                        .query(Long.class)
                        .single())
                .isEqualTo(1);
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
        jdbcClient
                .sql("UPDATE shops SET is_mall = TRUE WHERE id = :id")
                .param("id", seller.shopId())
                .update();
        assertMatches(seller, 1, "mall", "true");
    }

    @Test
    void customersFilterByRatingAndWhatShipsNow() throws Exception {
        Seller seller = approvedSeller();
        String product =
                create(seller, keyboard("Rated and ready", 1)).path("id").asString();

        assertMatches(seller, 0, "minStars", "1");
        rate(product, 2, 8);
        assertMatches(seller, 1, "minStars", "4");
        assertMatches(seller, 0, "minStars", "5");
        for (String wrong : new String[] {"0", "6", "x"}) {
            mockMvc.perform(get("/api/v1/products").param("minStars", wrong)).andExpect(status().isBadRequest());
        }

        assertMatches(seller, 0, "ready", "true");
        publishStock(product, true, Instant.now());
        assertMatches(seller, 1, "ready", "true");
        LocalDate today = LocalDate.now(Holiday.ZONE);
        shipsFrom(product, today.plusDays(1));
        assertMatches(seller, 0, "ready", "true");
        shipsFrom(product, today);
        assertMatches(seller, 1, "ready", "true");
        holiday(seller, today, today.plusDays(2)).andExpect(status().isOk());
        assertMatches(seller, 0, "ready", "true");
        holiday(seller, today.plusDays(1), today.plusDays(2)).andExpect(status().isOk());
        assertMatches(seller, 1, "ready", "true");
    }

    @Test
    void customersFilterByOptionsOfTheSameVariant() throws Exception {
        Seller seller = approvedSeller();
        String shirt = """
                {"name":"%s","description":"Soft","categoryId":"%s",
                 "optionGroups":[{"name":"%s","values":["Red","Blue"]},{"name":"Size","values":["S","M"]}],
                 "variants":[{"sku":"%s-1","price":100,"optionValues":["Red","S"]},
                             {"sku":"%s-2","price":100,"optionValues":["Blue","M"]}]}
                """;
        create(seller, shirt.formatted("Shirt one", ELECTRONICS, "Color", "A", "A"));
        create(seller, shirt.formatted("Shirt two", ELECTRONICS, "Color", "B", "B"));
        create(seller, shirt.formatted("Shirt three", ELECTRONICS, "COLOR", "C", "C"));
        create(seller, keyboard("No size", 1));

        assertMatches(seller, 3, "option", "size:m");
        assertMatches(seller, 3, "option", "Color:Red");
        assertMatches(seller, 4, "option", "Color:Red", "option", "Color:Black");
        assertMatches(seller, 3, "option", "Color:Blue", "option", "Size:M");
        // Both are there, but no variant has both
        assertMatches(seller, 0, "option", "Color:Red", "option", "Size:M");
        assertMatches(seller, 0, "option", "Color:M");
        for (String wrong : new String[] {"Color", ":Red", "Color:"}) {
            mockMvc.perform(get("/api/v1/products").param("option", wrong)).andExpect(status().isBadRequest());
        }

        // What is chosen already does not take the other choices away
        mockMvc.perform(get("/api/v1/products/options")
                        .param("shopId", seller.shopId().toString())
                        .param("option", "Size:M"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].name").value(contains("Color", "Size")))
                .andExpect(jsonPath("$[0].values").value(containsInAnyOrder("Red", "Blue", "Black", "White")))
                .andExpect(jsonPath("$[1].values").value(contains("S", "M")));
    }

    @Test
    void aChosenSizeHasToBeInStockItself() throws Exception {
        Seller seller = approvedSeller();
        JsonNode product = create(seller, keyboard("Only white is left", 1));
        String id = product.path("id").asString();
        UUID white = UUID.fromString(product.path("variants").get(1).path("id").asString());

        publishStock(id, true, List.of(white), Instant.now());
        assertMatches(seller, 1, "ready", "true");
        assertMatches(seller, 1, "ready", "true", "option", "Color:White");
        assertMatches(seller, 0, "ready", "true", "option", "Color:Black");
        assertMatches(seller, 1, "option", "Color:Black");

        // From a version of inventory-service that does not know which ones
        publishStock(id, true, Instant.now());
        assertMatches(seller, 1, "ready", "true", "option", "Color:Black");
        publishStock(id, false, List.of(), Instant.now());
        assertMatches(seller, 0, "ready", "true", "option", "Color:White");
    }

    @Test
    void customersSortByRatingAndByWhatSellsBest() throws Exception {
        Seller seller = approvedSeller();
        String single =
                create(seller, keyboard("One perfect review", 1)).path("id").asString();
        String many =
                create(seller, keyboard("Many good reviews", 2)).path("id").asString();
        String none = create(seller, keyboard("No review", 3)).path("id").asString();
        rate(single, 1, 5);
        rate(many, 40, 188);
        assertOrder(seller, "TOP_RATED", many, single, none);

        String customer = "buyer-" + UUID.randomUUID();
        completeOrder(customer, seller, none);
        completeOrder("other-" + customer, seller, none);
        completeOrder(customer, seller, single);
        // Somebody who buys it again is still one customer
        completeOrder(customer, seller, single);
        completeOrder(customer, seller, single);
        assertOrder(seller, "BEST_SELLING", none, single, many);
    }

    private void assertOrder(Seller seller, String sort, String... ids) throws Exception {
        for (int page = 0; page < ids.length; page++) {
            list(seller, sort, page).andExpect(jsonPath("$.items[0].id").value(ids[page]));
        }
    }

    private void rate(String product, int count, int sum) {
        jdbcClient
                .sql("UPDATE products SET rating_count = :count, rating_sum = :sum WHERE id = CAST(:id AS UUID)")
                .param("count", count)
                .param("sum", sum)
                .param("id", product)
                .update();
    }

    private void shipsFrom(String product, LocalDate day) {
        jdbcClient
                .sql("UPDATE products SET preorder_ships_on = :day WHERE id = CAST(:id AS UUID)")
                .param("day", day)
                .param("id", product)
                .update();
    }

    @Test
    void aMainCategoryShowsWhatIsInTheOnesBelow() throws Exception {
        Seller seller = approvedSeller();
        String slug = "below-" + UUID.randomUUID();
        UUID below = UUID.randomUUID();
        jdbcClient
                .sql("""
                        INSERT INTO categories (id, slug, name, parent_id, position)
                        VALUES (:id, :slug, 'Trackballs', CAST(:parent AS UUID), 1000)
                        """)
                .param("id", below)
                .param("slug", slug)
                .param("parent", ELECTRONICS)
                .update();
        String product = create(seller, keyboard("Ball", 1).replace(ELECTRONICS, below.toString()))
                .path("id")
                .asString();
        try {
            assertMatches(seller, 1, "category", slug);
            assertMatches(seller, 1, "category", "electronics");
            assertMatches(seller, 0, "category", "fashion");
            assertMatches(seller, 0, "category", "unknown");
            mockMvc.perform(get("/api/v1/products/{id}", product))
                    .andExpect(jsonPath("$.category.slug").value(slug))
                    .andExpect(jsonPath("$.parentCategory.slug").value("electronics"));
            assertThat(mockMvc.perform(get("/api/v1/seller/products/csv").with(asSeller(seller)))
                            .andReturn()
                            .getResponse()
                            .getContentAsString(StandardCharsets.UTF_8))
                    .contains(" > Trackballs,");
        } finally {
            // Other tests count on the categories of the migration
            jdbcClient
                    .sql("UPDATE products SET category_id = CAST(:to AS UUID) WHERE category_id = :id")
                    .param("to", ELECTRONICS)
                    .param("id", below)
                    .update();
            jdbcClient
                    .sql("DELETE FROM categories WHERE id = :id")
                    .param("id", below)
                    .update();
        }
    }

    @Test
    void specsAndSizeChartAreShownAndSurviveAFile() throws Exception {
        Seller seller = approvedSeller();
        String facts = """
                "specs":[{"name":"Material","value":"Aluminium"}],
                "sizeChart":{"measures":["Width (cm)"],"rows":[{"size":"75%","values":["32"]},{"size":"Full","values":[""]}]},
                """;
        String product = keyboard("With facts", 1);
        String id = create(seller, product.replace("\"variants\"", facts + "\"variants\""))
                .path("id")
                .asString();
        assertFacts(id);

        String exported = mockMvc.perform(get("/api/v1/seller/products/csv").with(asSeller(seller)))
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);
        importFile(seller, exported).andExpect(jsonPath("$.unchanged").value(1));
        importFile(seller, exported.replace("With facts", "Still with facts"))
                .andExpect(jsonPath("$.updated").value(1));
        assertFacts(id);

        String wrong = product.replace("\"variants\"", "\"specs\":[{\"name\":\"Empty\",\"value\":\"\"}],\"variants\"");
        post(seller, wrong).andExpect(status().isBadRequest());
        String uneven =
                "\"sizeChart\":{\"measures\":[\"a\",\"b\"],\"rows\":[{\"size\":\"M\",\"values\":[\"1\"]}]},\"variants\"";
        post(seller, product.replace("\"variants\"", uneven))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.type").value(containsString("size-chart-invalid")));
    }

    private void assertFacts(String id) throws Exception {
        mockMvc.perform(get("/api/v1/products/{id}", id))
                .andExpect(jsonPath("$.specs[0].name").value("Material"))
                .andExpect(jsonPath("$.specs[0].value").value("Aluminium"))
                .andExpect(jsonPath("$.sizeChart.measures").value(contains("Width (cm)")))
                .andExpect(jsonPath("$.sizeChart.rows[*].size").value(contains("75%", "Full")));
    }

    private void assertMatches(Seller seller, int expected, String... filters) throws Exception {
        var request = get("/api/v1/products").param("shopId", seller.shopId().toString());
        for (int i = 0; i < filters.length; i += 2) {
            request.param(filters[i], filters[i + 1]);
        }
        mockMvc.perform(request)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalItems").value(expected));
    }

    @Test
    void aSearchIsPopularWhenSeveralCustomersFindSomethingWithIt() throws Exception {
        Seller seller = approvedSeller();
        create(seller, keyboard("Trackball Deluxe", 1));
        for (String customer : List.of("a", "b", "c")) {
            countSearch(customer, "  Trackball   DELUXE ");
            countSearch(customer, "nothing is called like this");
        }
        // The same one again does not count
        for (int i = 0; i < 4; i++) {
            countSearch("a", "trackball");
        }
        jdbcClient.sql("""
                INSERT INTO search_terms (day, term, customer_keycloak_sub)
                SELECT current_date - 8, 'old', 'customer-' || n FROM generate_series(1, 5) n""").update();
        countSearch("b", "trackball");

        mockMvc.perform(get("/api/v1/products/popular-searches"))
                .andExpect(status().isOk())
                .andExpect(content().json("[\"trackball deluxe\"]", JsonCompareMode.STRICT));
        mockMvc.perform(MockMvcRequestBuilders.post("/api/v1/products/popular-searches")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"q\": \"trackball\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void whatMeansTheSameIsFoundToo() throws Exception {
        Seller seller = approvedSeller();
        create(seller, keyboard("Zitherofon case", 1));
        String url = "/api/v1/admin/search/synonyms";
        assertMatches(seller, 0, "q", "kithara");
        countSearch("customer-a", " Kithara ");
        countSearch("customer-b", "KITHARA");
        mockMvc.perform(get("/api/v1/admin/search/missed").with(asAdmin()))
                .andExpect(jsonPath("$[?(@.term=='kithara')].customers").value(2));
        mockMvc.perform(get("/api/v1/admin/search/missed").with(asSeller(seller)))
                .andExpect(status().isForbidden());

        saveSynonyms(MockMvcRequestBuilders.post(url), "[\"kithara\",\" KITHARA \"]")
                .andExpect(jsonPath("$.type").value(containsString("synonyms-too-few")));
        saveSynonyms(MockMvcRequestBuilders.post(url), "[\"kithara\"]").andExpect(status().isBadRequest());
        String id = jsonMapper
                .readTree(saveSynonyms(MockMvcRequestBuilders.post(url), "[\"Kithara\",\"zitherofon\"]")
                        .andExpect(status().isCreated())
                        .andReturn()
                        .getResponse()
                        .getContentAsString())
                .path("id")
                .asString();
        saveSynonyms(MockMvcRequestBuilders.post(url), "[\"kithara\",\"lyre\"]")
                .andExpect(jsonPath("$.type").value(containsString("synonym-taken")));
        assertMatches(seller, 1, "q", "kithara");
        assertMatches(seller, 1, "q", "ZITHEROFON");
        assertMatches(seller, 0, "q", "kithara bag");
        mockMvc.perform(get("/api/v1/admin/search/missed").with(asAdmin()))
                .andExpect(jsonPath("$[?(@.term=='kithara')]").isEmpty());

        saveSynonyms(put(url + "/" + id), "[\"lyre\",\"zitherofon\"]").andExpect(status().isOk());
        assertMatches(seller, 0, "q", "kithara");
        assertMatches(seller, 1, "q", "lyre");
        mockMvc.perform(delete(url + "/" + id).with(asAdmin())).andExpect(status().isNoContent());
        mockMvc.perform(delete(url + "/" + id).with(asAdmin())).andExpect(status().isNotFound());
        assertMatches(seller, 0, "q", "lyre");
    }

    private ResultActions saveSynonyms(MockHttpServletRequestBuilder request, String words) throws Exception {
        return mockMvc.perform(
                request.with(asAdmin()).contentType(MediaType.APPLICATION_JSON).content("{\"words\":" + words + "}"));
    }

    @Test
    void aProductShowsAVideoThatBrowsersReadInParts() throws Exception {
        Seller seller = approvedSeller();
        String id = create(seller, keyboard("Clip", 1)).path("id").asString();
        byte[] clip = new byte[2000];
        System.arraycopy(new byte[] {0, 0, 0, 24, 'f', 't', 'y', 'p', 'i', 's', 'o', 'm'}, 0, clip, 0, 12);
        clip[1999] = 7;
        sendVideo(seller, id, "video/mp4", new byte[20])
                .andExpect(jsonPath("$.type").value(containsString("video-type")));
        sendVideo(seller, id, "video/mp4", new byte[15 * 1024 * 1024 + 1])
                .andExpect(jsonPath("$.type").value(containsString("video-too-large")));
        sendVideo(approvedSeller(), id, "video/mp4", clip).andExpect(status().isNotFound());

        String old = uploadVideo(seller, id, clip);
        String url = uploadVideo(seller, id, clip);
        mockMvc.perform(get(old)).andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/products/{id}", id))
                .andExpect(jsonPath("$.videoUrl").value(url));
        mockMvc.perform(get(url))
                .andExpect(status().isOk())
                .andExpect(content().contentType("video/mp4"))
                .andExpect(content().bytes(clip));
        mockMvc.perform(get(url).header("Range", "bytes=1998-"))
                .andExpect(status().isPartialContent())
                .andExpect(header().string("Content-Range", "bytes 1998-1999/2000"))
                .andExpect(content().bytes(new byte[] {0, 7}));
        for (String wrong : List.of("bytes=2000-", "bytes=x")) {
            mockMvc.perform(get(url).header("Range", wrong)).andExpect(status().isRequestedRangeNotSatisfiable());
        }
        blockProduct(id, true);
        mockMvc.perform(get(url)).andExpect(status().isNotFound());
        blockProduct(id, false);
        mockMvc.perform(delete("/api/v1/seller/products/{id}/video", id).with(asSeller(seller)))
                .andExpect(status().isNoContent());
        mockMvc.perform(get(url)).andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/products/{id}", id))
                .andExpect(jsonPath("$.videoUrl").isEmpty());
    }

    private ResultActions sendVideo(Seller seller, String productId, String type, byte[] content) throws Exception {
        return mockMvc.perform(put("/api/v1/seller/products/{id}/video", productId)
                .with(asSeller(seller))
                .contentType(type)
                .content(content));
    }

    private String uploadVideo(Seller seller, String productId, byte[] content) throws Exception {
        return jsonMapper
                .readTree(sendVideo(seller, productId, "video/mp4", content)
                        .andExpect(status().isOk())
                        .andReturn()
                        .getResponse()
                        .getContentAsString())
                .path("videoUrl")
                .asString();
    }

    @Test
    void bannersAreShownWithAPictureWhileTheyRun() throws Exception {
        String url = "/api/v1/admin/banners";
        Instant now = Instant.now();
        String banner = "{\"title\":\" Sale \",\"link\":\"%s\",\"startsAt\":\"%s\",\"endsAt\":%s}";
        String running = banner.formatted("/?category=fashion", now.minusSeconds(60), "null");
        for (String elsewhere : List.of("https://example.com", "//example.com", "/\\\\example.com", "shops", "/a b")) {
            saveBanner(MockMvcRequestBuilders.post(url), banner.formatted(elsewhere, now, "null"))
                    .andExpect(status().isBadRequest());
        }
        saveBanner(MockMvcRequestBuilders.post(url), banner.formatted("/", now, "\"" + now + "\""))
                .andExpect(status().isBadRequest());
        mockMvc.perform(MockMvcRequestBuilders.post(url)
                        .with(asCustomer("someone"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(running))
                .andExpect(status().isForbidden());
        String id = jsonMapper
                .readTree(saveBanner(MockMvcRequestBuilders.post(url), running)
                        .andExpect(status().isCreated())
                        .andReturn()
                        .getResponse()
                        .getContentAsString())
                .path("id")
                .asString();
        String shown = "$[?(@.id=='%s')]".formatted(id);
        mockMvc.perform(get("/api/v1/banners"))
                .andExpect(status().isOk())
                .andExpect(jsonPath(shown).isEmpty());

        String old = uploadBannerPicture(id);
        String picture = uploadBannerPicture(id);
        mockMvc.perform(get(old)).andExpect(status().isNotFound());
        mockMvc.perform(get(picture)).andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/banners"))
                .andExpect(jsonPath(shown + ".title").value("Sale"))
                .andExpect(jsonPath(shown + ".imageUrl").value(picture));

        saveBanner(put(url + "/" + id), banner.formatted("/", now.plusSeconds(3600), "null"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.imageUrl").value(picture));
        mockMvc.perform(get("/api/v1/banners")).andExpect(jsonPath(shown).isEmpty());
        mockMvc.perform(delete(url + "/" + id).with(asAdmin())).andExpect(status().isNoContent());
        mockMvc.perform(get(picture)).andExpect(status().isNotFound());
        mockMvc.perform(get(url).with(asAdmin())).andExpect(jsonPath(shown).isEmpty());
    }

    private ResultActions saveBanner(MockHttpServletRequestBuilder request, String body) throws Exception {
        return mockMvc.perform(
                request.with(asAdmin()).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private String uploadBannerPicture(String id) throws Exception {
        return jsonMapper
                .readTree(mockMvc.perform(put("/api/v1/admin/banners/{id}/picture", id)
                                .with(asAdmin())
                                .contentType(MediaType.IMAGE_PNG)
                                .content(picture(30, 10)))
                        .andExpect(status().isOk())
                        .andReturn()
                        .getResponse()
                        .getContentAsString())
                .path("imageUrl")
                .asString();
    }

    private void countSearch(String customer, String text) throws Exception {
        mockMvc.perform(MockMvcRequestBuilders.post("/api/v1/products/popular-searches")
                        .with(asCustomer(customer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"q\": \"" + text + "\"}"))
                .andExpect(status().isNoContent());
    }

    @Test
    void sellersSeeWhichOfTheirProductsAreLookedAtMost() throws Exception {
        Seller seller = approvedSeller();
        String first = create(seller, keyboard("First", 1)).path("id").asString();
        String second = create(seller, keyboard("Second", 2)).path("id").asString();
        // Anybody counts, also without a login
        for (String id : List.of(second, first, second, UUID.randomUUID().toString())) {
            mockMvc.perform(MockMvcRequestBuilders.post("/api/v1/products/{id}/views", id))
                    .andExpect(status().isNoContent());
        }
        jdbcClient
                .sql("INSERT INTO product_views (product_id, day, views) VALUES (:id, current_date - 40, 9)")
                .param("id", UUID.fromString(first))
                .update();
        blockProduct(first, true);
        mockMvc.perform(MockMvcRequestBuilders.post("/api/v1/products/{id}/views", first))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/v1/seller/products/views").with(asSeller(seller)))
                .andExpect(jsonPath("$.total").value(3))
                .andExpect(jsonPath("$.products[0].productId").value(second))
                .andExpect(jsonPath("$.products[0].views").value(2))
                .andExpect(jsonPath("$.products[1].views").value(1));
        mockMvc.perform(get("/api/v1/seller/products/views").param("days", "90").with(asSeller(seller)))
                .andExpect(jsonPath("$.products[0].productId").value(first))
                .andExpect(jsonPath("$.products[0].views").value(10));
        mockMvc.perform(get("/api/v1/seller/products/views").with(asSeller(approvedSeller())))
                .andExpect(jsonPath("$.total").value(0));
        mockMvc.perform(get("/api/v1/seller/products/views").with(asCustomer("customer")))
                .andExpect(status().isForbidden());
    }

    @Test
    void aWishlistShowsWhatIsStillOnSaleNewestEntryFirst() throws Exception {
        Seller seller = approvedSeller();
        String first = create(seller, keyboard("First", 1)).path("id").asString();
        String second = create(seller, keyboard("Second", 2)).path("id").asString();
        RequestPostProcessor customer = asCustomer("customer-" + UUID.randomUUID());

        for (String id : List.of(second, first, first)) {
            mockMvc.perform(put("/api/v1/wishlist/{id}", id).with(customer)).andExpect(status().isNoContent());
        }
        mockMvc.perform(get("/api/v1/wishlist").with(customer))
                .andExpect(jsonPath("$.totalItems").value(2))
                .andExpect(jsonPath("$.items[0].id").value(first))
                .andExpect(jsonPath("$.items[1].id").value(second));
        mockMvc.perform(get("/api/v1/wishlist").with(asCustomer("someone-else")))
                .andExpect(jsonPath("$.totalItems").value(0));

        blockProduct(first, true);
        mockMvc.perform(get("/api/v1/wishlist").with(customer))
                .andExpect(jsonPath("$.totalItems").value(1));
        mockMvc.perform(get("/api/v1/wishlist/product-ids").with(customer))
                .andExpect(jsonPath("$.length()").value(2));
        mockMvc.perform(put("/api/v1/wishlist/{id}", first).with(asCustomer("someone-else")))
                .andExpect(status().isNotFound());

        mockMvc.perform(delete("/api/v1/wishlist/{id}", second).with(customer)).andExpect(status().isNoContent());
        mockMvc.perform(get("/api/v1/wishlist").with(customer))
                .andExpect(jsonPath("$.totalItems").value(0));
        mockMvc.perform(get("/api/v1/wishlist")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/wishlist").with(asAdmin())).andExpect(status().isForbidden());
    }

    @Test
    void onlyCustomersWhoReceivedAProductReviewItAndItsRatingFollows() throws Exception {
        Seller seller = approvedSeller();
        String product = create(seller, keyboard("Reviewed", 0)).path("id").asString();
        String first = "customer-" + UUID.randomUUID();
        String second = "customer-" + UUID.randomUUID();
        String url = "/api/v1/products/" + product + "/reviews";
        writeReview(url, first, 5, "Great")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.type").value(containsString("not-purchased")));

        completeOrder(first, seller, product);
        completeOrder(second, seller, product);
        completeOrder(seller.sub(), seller, product);
        writeReview(url, first, 5, "Great").andExpect(jsonPath("$.reviewerName").value("s***i"));
        writeReview(url, second, 2, " Loud ").andExpect(jsonPath("$.text").value("Loud"));
        writeReview(url, first, 4, "Good").andExpect(jsonPath("$.stars").value(4));
        writeReview(url, first, 6, "").andExpect(status().isBadRequest());
        writeReview(url, seller.sub(), 5, "Mine").andExpect(status().isConflict());

        mockMvc.perform(get(url))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalItems").value(2))
                .andExpect(jsonPath("$.items[0].text").value("Loud"))
                .andExpect(jsonPath("$.items[0].customerKeycloakSub").doesNotExist());
        mockMvc.perform(get("/api/v1/products/{id}", product))
                .andExpect(jsonPath("$.ratingAverage").value(3.0))
                .andExpect(jsonPath("$.ratingCount").value(2));
        mockMvc.perform(get("/api/v1/products").param("shopId", seller.shopId().toString()))
                .andExpect(jsonPath("$.items[0].ratingAverage").value(3.0));
        mockMvc.perform(get(url + "/mine")).andExpect(status().isForbidden());
        mockMvc.perform(get(url + "/mine").with(asCustomer(first)))
                .andExpect(jsonPath("$.allowed").value(true))
                .andExpect(jsonPath("$.review.stars").value(4));

        String badReview = jdbcClient
                .sql("SELECT id FROM reviews WHERE customer_keycloak_sub = :sub")
                .param("sub", second)
                .query(String.class)
                .single();
        MockHttpServletRequestBuilder removal = delete("/api/v1/admin/reviews/{id}", badReview)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"reason\":\"Rude\"}");
        mockMvc.perform(removal.with(asSeller(seller))).andExpect(status().isForbidden());
        mockMvc.perform(removal.with(asAdmin())).andExpect(status().isNoContent());
        mockMvc.perform(removal.with(asAdmin())).andExpect(status().isNotFound());
        writeReview(url, second, 1, "Again").andExpect(status().isConflict());
        mockMvc.perform(delete(url + "/mine").with(asCustomer(first))).andExpect(status().isNoContent());
        mockMvc.perform(get("/api/v1/products/{id}", product))
                .andExpect(jsonPath("$.ratingAverage").isEmpty())
                .andExpect(jsonPath("$.ratingCount").value(0));
    }

    @Test
    void reviewsShowThePicturesOfTheirCustomers() throws Exception {
        Seller seller = approvedSeller();
        String product = create(seller, keyboard("Pictured", 0)).path("id").asString();
        String customer = "customer-" + UUID.randomUUID();
        String url = "/api/v1/products/" + product + "/reviews";
        completeOrder(customer, seller, product);
        String mine = url + "/mine";
        sendPicture(mine, asCustomer(customer), picture(20, 20)).andExpect(status().isNotFound());
        writeReview(url, customer, 5, "Look").andExpect(jsonPath("$.imageUrls").isEmpty());
        for (int i = 0; i < Review.MAX_PICTURES; i++) {
            sendPicture(mine, asCustomer(customer), picture(1000, 900)).andExpect(status().isNoContent());
        }
        sendPicture(mine, asCustomer(customer), picture(20, 20))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.type").value(containsString("pictures-full")));
        sendPicture(mine, asCustomer(customer), "<svg/>".getBytes(StandardCharsets.UTF_8))
                .andExpect(status().isBadRequest());

        List<String> urls = pictureUrlsOf(url);
        assertThat(urls).hasSize(Review.MAX_PICTURES);
        // Changing the text keeps them
        writeReview(url, customer, 4, "Look again")
                .andExpect(jsonPath("$.imageUrls.length()").value(4));
        listShopReviews(seller, false)
                .andExpect(jsonPath("$.items[0].review.imageUrls.length()").value(4));
        mockMvc.perform(get(urls.getFirst()).param("size", "small"))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.IMAGE_JPEG));
        mockMvc.perform(get("/api/v1/my-data/catalog-service").with(asCustomer(customer)))
                .andExpect(jsonPath("$.reviews[0].pictures[0]").value(urls.getFirst()));

        String second = mine + "/pictures/" + pictureId(urls.get(1));
        mockMvc.perform(delete(second).with(asCustomer("somebody-else"))).andExpect(status().isNotFound());
        mockMvc.perform(delete(second).with(asCustomer(customer))).andExpect(status().isNoContent());
        mockMvc.perform(get(urls.get(1))).andExpect(status().isNotFound());
        assertThat(pictureUrlsOf(url)).containsExactly(urls.get(0), urls.get(2), urls.get(3));

        mockMvc.perform(delete(mine).with(asCustomer(customer))).andExpect(status().isNoContent());
        mockMvc.perform(get(urls.getFirst())).andExpect(status().isNotFound());
        assertThat(jdbcClient
                        .sql("SELECT count(*) FROM unused_pictures WHERE picture_id IN (:ids)")
                        .param(
                                "ids",
                                urls.stream()
                                        .map(ProductCatalogIntegrationTest::pictureId)
                                        .map(UUID::fromString)
                                        .toList())
                        .query(Long.class)
                        .single())
                .isEqualTo(4);
    }

    @Test
    void theMostHelpfulReviewComesFirst() throws Exception {
        Seller seller = approvedSeller();
        String product = create(seller, keyboard("Helpful", 0)).path("id").asString();
        String url = "/api/v1/products/" + product + "/reviews";
        String writer = "writer-" + UUID.randomUUID();
        for (String customer : List.of(writer, "newer-" + UUID.randomUUID())) {
            completeOrder(customer, seller, product);
            writeReview(url, customer, 4, customer);
        }
        JsonNode reviews = jsonMapper
                .readTree(mockMvc.perform(get(url)).andReturn().getResponse().getContentAsString())
                .path("items");
        assertThat(reviews.path(1).path("text").asString()).isEqualTo(writer);
        String helpful = url + "/" + reviews.path(1).path("id").asString() + "/helpful";
        String reader = "reader-" + UUID.randomUUID();

        // Twice is once
        mockMvc.perform(put(helpful).with(asCustomer(reader))).andExpect(status().isNoContent());
        mockMvc.perform(put(helpful).with(asCustomer(reader))).andExpect(status().isNoContent());
        mockMvc.perform(put(helpful).with(asCustomer(writer))).andExpect(status().isConflict());
        mockMvc.perform(put(helpful)).andExpect(status().isUnauthorized());
        mockMvc.perform(put(url + "/" + UUID.randomUUID() + "/helpful").with(asCustomer(reader)))
                .andExpect(status().isNotFound());
        mockMvc.perform(get(url))
                .andExpect(jsonPath("$.items[0].text").value(writer))
                .andExpect(jsonPath("$.items[0].helpfulCount").value(1));
        mockMvc.perform(get(url + "/mine").with(asCustomer(reader)))
                .andExpect(jsonPath("$.helpfulIds[0]")
                        .value(reviews.path(1).path("id").asString()));

        mockMvc.perform(delete(helpful).with(asCustomer(reader))).andExpect(status().isNoContent());
        mockMvc.perform(delete(helpful).with(asCustomer(reader))).andExpect(status().isNoContent());
        mockMvc.perform(get(url)).andExpect(jsonPath("$.items[1].helpfulCount").value(0));

        String third = "third-" + UUID.randomUUID();
        completeOrder(third, seller, product);
        writeReview(url, third, 2, "Two stars");
        mockMvc.perform(get(url).param("stars", "2"))
                .andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].text").value("Two stars"))
                .andExpect(jsonPath("$.starCounts", contains(0, 1, 0, 2, 0)))
                .andExpect(jsonPath("$.pictureCount").value(0));
        mockMvc.perform(get(url).param("pictures", "true"))
                .andExpect(jsonPath("$.totalItems").value(0));
        mockMvc.perform(get(url).param("stars", "6")).andExpect(status().isBadRequest());

        mockMvc.perform(put(helpful).with(asCustomer(reader))).andExpect(status().isNoContent());
        UUID eventId = UUID.randomUUID();
        send(
                AccountDeletedEvent.TOPIC,
                seller,
                new EventEnvelope<>(
                        eventId,
                        AccountDeletedEvent.TOPIC,
                        1,
                        Instant.now(),
                        null,
                        new AccountDeletedEvent(UUID.randomUUID(), reader, Instant.now())));
        await().atMost(TIMEOUT).until(() -> isProcessed(eventId));
        mockMvc.perform(get(url)).andExpect(jsonPath("$.items[1].helpfulCount").value(0));
    }

    private List<String> pictureUrlsOf(String reviewsUrl) throws Exception {
        return jsonMapper
                .readTree(mockMvc.perform(get(reviewsUrl))
                        .andReturn()
                        .getResponse()
                        .getContentAsString())
                .path("items")
                .path(0)
                .path("imageUrls")
                .valueStream()
                .map(JsonNode::asString)
                .toList();
    }

    private ResultActions writeReview(String url, String customer, int stars, String text) throws Exception {
        return mockMvc.perform(put(url + "/mine")
                .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER"))
                        .jwt(builder -> builder.subject(customer).claim("preferred_username", "somchai")))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"stars\":%d,\"text\":\"%s\"}".formatted(stars, text)));
    }

    private void completeOrder(String customer, Seller seller, String product) {
        UUID eventId = UUID.randomUUID();
        send(
                OrderChangedEvent.TOPIC,
                seller,
                new EventEnvelope<>(
                        eventId,
                        OrderChangedEvent.TOPIC,
                        1,
                        Instant.now(),
                        null,
                        new OrderChangedEvent(
                                UUID.randomUUID(),
                                customer,
                                seller.sub(),
                                "Shop",
                                OrderChangedEvent.Change.COMPLETED,
                                null,
                                List.of(new OrderChangedEvent.Item(UUID.fromString(product), "Reviewed")),
                                null,
                                Instant.now())));
        await().atMost(TIMEOUT).until(() -> isProcessed(eventId));
    }

    @Test
    void whoBoughtSomethingIsAskedOnceForAReview() throws Exception {
        Seller seller = approvedSeller();
        String reviewed =
                create(seller, keyboard("Reviewed early", 0)).path("id").asString();
        String first = create(seller, keyboard("Forgotten", 1)).path("id").asString();
        String second = create(seller, keyboard("Forgotten too", 2)).path("id").asString();
        String hidden = create(seller, keyboard("Not on sale", 3)).path("id").asString();
        String customer = "customer-" + UUID.randomUUID();
        String other = "customer-" + UUID.randomUUID();
        for (String product : List.of(reviewed, first, second)) {
            completeOrder(customer, seller, product);
        }
        completeOrder(other, seller, hidden);
        writeReview("/api/v1/products/" + reviewed + "/reviews", customer, 5, "Good")
                .andExpect(status().isOk());
        hide(seller, hidden, "true").andExpect(status().isNoContent());

        reminders.remindDue();
        assertThat(news(first)).isEmpty();
        assertThat(news(second)).isEmpty();
        jdbcClient
                .sql(
                        "UPDATE purchases SET remind_at = remind_at - INTERVAL '3 days' WHERE customer_keycloak_sub IN (:subs)")
                .param("subs", List.of(customer, other))
                .update();
        reminders.remindDue();
        reminders.remindDue();

        // One question for everything that was bought together
        assertThat(Stream.concat(news(first).stream(), news(second).stream()))
                .containsExactly("REVIEW_REMINDER:" + customer);
        assertThat(news(reviewed)).containsExactly("REVIEWED:" + seller.sub());
        assertThat(news(hidden)).isEmpty();
    }

    @Test
    void theSellerHearsOfLowStockWithTheNameOfTheProduct() throws Exception {
        Seller seller = approvedSeller();
        String product = create(seller, keyboard("Nearly gone", 0)).path("id").asString();
        for (boolean hidden : new boolean[] {false, true}) {
            hide(seller, product, String.valueOf(hidden)).andExpect(status().isNoContent());
            UUID eventId = UUID.randomUUID();
            send(
                    StockLowEvent.TOPIC,
                    seller,
                    new EventEnvelope<>(
                            eventId,
                            StockLowEvent.TOPIC,
                            1,
                            Instant.now(),
                            null,
                            new StockLowEvent(UUID.fromString(product), Instant.now())));
            await().atMost(TIMEOUT).until(() -> isProcessed(eventId));
        }
        assertThat(news(product)).containsExactly("LOW_STOCK:" + seller.sub());
    }

    @Test
    void theSellerRepliesToAReviewAndBothHearOfEachOther() throws Exception {
        Seller seller = approvedSeller();
        String product = create(seller, keyboard("Discussed", 0)).path("id").asString();
        String customer = "customer-" + UUID.randomUUID();
        String url = "/api/v1/products/" + product + "/reviews";
        completeOrder(customer, seller, product);
        String review = jsonMapper
                .readTree(writeReview(url, customer, 2, "Late")
                        .andReturn()
                        .getResponse()
                        .getContentAsByteArray())
                .path("id")
                .asString();
        writeReview(url, customer, 3, "Late but good")
                .andExpect(jsonPath("$.sellerReply").isEmpty());

        listShopReviews(seller, true)
                .andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].productName").value("Discussed"))
                .andExpect(jsonPath("$.items[0].review.text").value("Late but good"));
        reply(approvedSeller(), review, "Not mine").andExpect(status().isNotFound());
        reply(seller, review, " ").andExpect(status().isBadRequest());
        reply(seller, review, " Sorry! ").andExpect(status().isNoContent());
        reply(seller, review, "Sorry, we ship faster now").andExpect(status().isNoContent());
        listShopReviews(seller, true).andExpect(jsonPath("$.totalItems").value(0));
        writeReview(url, customer, 4, "Better").andExpect(jsonPath("$.stars").value(4));
        mockMvc.perform(get(url))
                .andExpect(jsonPath("$.items[0].sellerReply").value("Sorry, we ship faster now"))
                .andExpect(jsonPath("$.items[0].sellerRepliedAt").isNotEmpty());
        assertThat(news(product)).containsExactly("REVIEWED:" + seller.sub(), "REVIEW_REPLIED:" + customer);

        mockMvc.perform(delete("/api/v1/seller/reviews/{id}/reply", review).with(asSeller(seller)))
                .andExpect(status().isNoContent());
        listShopReviews(seller, false)
                .andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].review.sellerReply").isEmpty());
    }

    @Test
    void whoDeletesTheAccountIsForgottenButTheReviewStays() throws Exception {
        Seller seller = approvedSeller();
        String product = create(seller, keyboard("Remembered", 0)).path("id").asString();
        String customer = "customer-" + UUID.randomUUID();
        String url = "/api/v1/products/" + product + "/reviews";
        completeOrder(customer, seller, product);
        writeReview(url, customer, 5, "Great").andExpect(status().isOk());
        sendPicture(url + "/mine", asCustomer(customer), picture(20, 20)).andExpect(status().isNoContent());
        mockMvc.perform(put("/api/v1/wishlist/{id}", product).with(asCustomer(customer)))
                .andExpect(status().isNoContent());
        mockMvc.perform(get("/api/v1/my-data/catalog-service").with(asCustomer(customer)))
                .andExpect(jsonPath("$.wishlist[0].name").value("Remembered"))
                .andExpect(jsonPath("$.reviews[0].text").value("Great"));

        UUID eventId = UUID.randomUUID();
        send(
                AccountDeletedEvent.TOPIC,
                seller,
                new EventEnvelope<>(
                        eventId,
                        AccountDeletedEvent.TOPIC,
                        1,
                        Instant.now(),
                        null,
                        new AccountDeletedEvent(UUID.randomUUID(), customer, Instant.now())));
        await().atMost(TIMEOUT).until(() -> isProcessed(eventId));
        mockMvc.perform(get(url))
                .andExpect(jsonPath("$.items[0].text").value("Great"))
                .andExpect(jsonPath("$.items[0].reviewerName").value(""))
                .andExpect(jsonPath("$.items[0].imageUrls").isEmpty());
        mockMvc.perform(get("/api/v1/my-data/catalog-service").with(asCustomer(customer)))
                .andExpect(jsonPath("$.wishlist").isEmpty());
        writeReview(url, customer, 1, "Again").andExpect(status().isConflict());
    }

    @Test
    void manyProductsAreAddedAndEditedWithOneFile() throws Exception {
        Seller seller = approvedSeller();
        String category = jdbcClient
                .sql("SELECT name FROM categories WHERE id = CAST(:id AS UUID)")
                .param("id", ELECTRONICS)
                .query(String.class)
                .single();
        String header =
                "name,description,category,option1_name,option1_value,sku,price,sale_price,sale_starts,sale_ends,"
                        + "opening_stock\n";
        String file = header
                + "Shirt,\"Soft, warm\",%s,Size,M,SH-M,\"1,250.00\",1000,2027-01-01 00:00,2/1/2027 0:00,5\n"
                + "Mug,White,%s,,,MUG,99.5,,,,\n"
                + "Shirt,ignored,%s,Size,L,SH-L,1300,,,,\n"
                + "Nameless category,x,Nope,,,NC,1,,,,\n"
                + "Cheap,x,%s,,,CH,abc,,,,\n"
                + "%s,x,%s,,,LONG,1,,,,\n";
        file = file.formatted(category, category, category, category, "n".repeat(151), category);
        importFile(seller, file)
                .andExpect(jsonPath("$.created").value(2))
                .andExpect(jsonPath("$.errors[*].line").value(contains(5, 6, 7)))
                .andExpect(jsonPath("$.errors[*].code")
                        .value(contains("csv-category-unknown", "price-invalid", "field-invalid")))
                .andExpect(jsonPath("$.errors[2].field").value("name"));
        // Sent again, nothing is there twice
        importFile(seller, file)
                .andExpect(jsonPath("$.created").value(0))
                .andExpect(jsonPath("$.unchanged").value(2));

        String exported = mockMvc.perform(get("/api/v1/seller/products/csv").with(asSeller(seller)))
                .andExpect(header().string("Content-Type", "text/csv;charset=UTF-8"))
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);
        assertThat(exported)
                .contains("Shirt,\"Soft, warm\"," + category
                        + ",Size,M,,,,,SH-M,1250.00,1000.00,2027-01-01 00:00,2027-01-02 00:00,");
        importFile(seller, exported).andExpect(jsonPath("$.unchanged").value(2));
        importFile(seller, exported.replace("99.50", "89.50"))
                .andExpect(jsonPath("$.updated").value(1))
                .andExpect(jsonPath("$.unchanged").value(1));
        // The ids in the file are of no use to another shop
        importFile(approvedSeller(), exported)
                .andExpect(jsonPath("$.updated").value(0))
                .andExpect(jsonPath("$.errors[*].code").value(contains("csv-id-invalid", "csv-id-invalid")));
        importFile(seller, "name,sku\nShirt,X\n", status().isBadRequest())
                .andExpect(jsonPath("$.type").value(containsString("csv-columns")));
        assertThat(jdbcClient
                        .sql("""
                        SELECT concat_ws(':', payload #>> '{payload,sku}', payload #>> '{payload,openingStock}')
                        FROM outbox_events
                        WHERE event_type = :topic AND payload #>> '{payload,shopId}' = :shop
                        ORDER BY 1
                        """)
                        .param("topic", VariantCreatedEvent.TOPIC)
                        .param("shop", seller.shopId().toString())
                        .query(String.class)
                        .list())
                .containsExactly("MUG", "SH-L", "SH-M:5");
    }

    @Test
    void aCustomerAndAShopWriteToEachOther() throws Exception {
        Seller seller = approvedSeller();
        String customer = "customer-" + UUID.randomUUID();
        String productId = create(seller, keyboard("Asked about", 0)).path("id").asString();
        String thread = "/api/v1/conversations/" + seller.shopId();
        mockMvc.perform(get(thread + "/messages").with(asCustomer(customer)))
                .andExpect(jsonPath("$.name").value("Shop"))
                .andExpect(jsonPath("$.messages").isEmpty());

        write(thread, asCustomer(customer), "Is it loud?", productId).andExpect(status().isNoContent());
        write(thread, asCustomer(customer), " Hello? ", null).andExpect(status().isNoContent());
        write(thread, asCustomer(customer), " ", null).andExpect(status().isBadRequest());
        write(thread, asCustomer(customer), "x", UUID.randomUUID().toString()).andExpect(status().isNotFound());
        write(thread, asCustomer(seller.sub()), "Me", null)
                .andExpect(jsonPath("$.type").value(containsString("own-shop")));
        write("/api/v1/conversations/" + UUID.randomUUID(), asCustomer(customer), "x", null)
                .andExpect(status().isNotFound());

        JsonNode summary = body(get("/api/v1/seller/conversations").with(asSeller(seller)))
                .path("items")
                .path(0);
        assertThat(summary.path("name").asString()).isEqualTo(customer);
        assertThat(summary.path("lastText").asString()).isEqualTo("Hello?");
        assertThat(summary.path("unread").asInt()).isEqualTo(2);
        String ofShop = "/api/v1/seller/conversations/" + summary.path("id").asString();
        JsonNode messages =
                body(get(ofShop + "/messages").with(asSeller(seller))).path("messages");
        assertThat(messages.path(0).path("productName").asString()).isEqualTo("Asked about");
        long first = messages.path(0).path("id").asLong();
        long second = messages.path(1).path("id").asLong();
        markRead(ofShop, asSeller(seller), Long.MAX_VALUE);
        write(ofShop, asSeller(seller), "No", null).andExpect(status().isNoContent());

        // Another shop has no way in
        Seller other = approvedSeller();
        mockMvc.perform(get(ofShop + "/messages").with(asSeller(other))).andExpect(status().isNotFound());
        write(ofShop, asSeller(other), "x", null).andExpect(status().isNotFound());

        mockMvc.perform(get(thread + "/messages")
                        .param("after", String.valueOf(second))
                        .with(asCustomer(customer)))
                .andExpect(jsonPath("$.messages[*].text").value(contains("No")))
                .andExpect(jsonPath("$.messages[0].fromShop").value(true))
                .andExpect(jsonPath("$.otherReadId").value(greaterThan((int) second)));
        mockMvc.perform(get(thread + "/messages")
                        .param("before", String.valueOf(second))
                        .with(asCustomer(customer)))
                .andExpect(jsonPath("$.messages[*].id").value(contains((int) first)));
        mockMvc.perform(get("/api/v1/conversations").with(asCustomer(customer)))
                .andExpect(jsonPath("$.items[0].name").value("Shop"))
                .andExpect(jsonPath("$.items[0].unread").value(1));
        // One for the two questions, one for the answer
        assertThat(jdbcClient
                        .sql("""
                        SELECT payload #>> '{payload,recipientKeycloakSub}' FROM outbox_events
                        WHERE event_type = :topic AND payload #>> '{payload,shopId}' = :shop
                        ORDER BY payload #>> '{payload,sentAt}'
                        """)
                        .param("topic", ChatMessageSentEvent.TOPIC)
                        .param("shop", seller.shopId().toString())
                        .query(String.class)
                        .list())
                .containsExactly(seller.sub(), customer);
        for (int i = 0; i < 30; i++) {
            write(thread, asCustomer(customer), "?", null).andExpect(status().isNoContent());
        }
        write(thread, asCustomer(customer), "?", null)
                .andExpect(jsonPath("$.type").value(containsString("chat-unread")));

        mockMvc.perform(get("/api/v1/my-data/catalog-service").with(asCustomer(customer)))
                .andExpect(jsonPath("$.chatMessages[0].text").value("Is it loud?"));
        UUID eventId = publishBlock(seller, true, Instant.now());
        await().atMost(TIMEOUT).until(() -> isProcessed(eventId));
        write(thread, asCustomer(customer), "x", null)
                .andExpect(jsonPath("$.type").value(containsString("shop-closed")));
        UUID deletion = UUID.randomUUID();
        send(
                AccountDeletedEvent.TOPIC,
                seller,
                new EventEnvelope<>(
                        deletion,
                        AccountDeletedEvent.TOPIC,
                        1,
                        Instant.now(),
                        null,
                        new AccountDeletedEvent(UUID.randomUUID(), customer, Instant.now())));
        await().atMost(TIMEOUT).until(() -> isProcessed(deletion));
        mockMvc.perform(get("/api/v1/seller/conversations").with(asSeller(seller)))
                .andExpect(jsonPath("$.totalItems").value(0));
    }

    @Test
    void aClosedShopAnswersByItselfOnce() throws Exception {
        Seller seller = approvedSeller();
        String customer = "customer-" + UUID.randomUUID();
        String url = "/api/v1/seller/conversations/auto-reply";
        String thread = "/api/v1/conversations/" + seller.shopId();
        mockMvc.perform(get(url).with(asSeller(seller)))
                .andExpect(jsonPath("$.setting").isEmpty());
        // Never open today, tomorrow or yesterday, whenever this test runs
        DayOfWeek otherDay = LocalDate.now(Holiday.ZONE).plusDays(3).getDayOfWeek();
        String setting =
                "{\"text\":\" Back at nine \",\"openDays\":[\"%s\"],\"opensAt\":\"09:00\",\"closesAt\":\"18:30\"}"
                        .formatted(otherDay);
        saveAutoReply(url, seller, setting.replace("[\"" + otherDay + "\"]", "[]"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(put(url).with(asCustomer(customer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(setting))
                .andExpect(status().isForbidden());
        saveAutoReply(url, seller, setting).andExpect(status().isNoContent());
        mockMvc.perform(get(url).with(asSeller(seller)))
                .andExpect(jsonPath("$.setting.text").value("Back at nine"))
                .andExpect(jsonPath("$.setting.openDays", contains(otherDay.name())))
                .andExpect(jsonPath("$.setting.closesAt").value(containsString("18:30")));

        write(thread, asCustomer(customer), "Hello?", null).andExpect(status().isNoContent());
        write(thread, asCustomer(customer), "Anybody?", null).andExpect(status().isNoContent());
        mockMvc.perform(get(thread + "/messages").with(asCustomer(customer)))
                .andExpect(jsonPath("$.messages[*].text", contains("Hello?", "Back at nine", "Anybody?")))
                .andExpect(jsonPath("$.messages[*].automatic", contains(false, true, false)))
                .andExpect(jsonPath("$.otherReadId").value(0));
        // Nobody in the shop has read anything, and its own first answer is still news for the customer
        JsonNode summary = body(get("/api/v1/seller/conversations").with(asSeller(seller)))
                .path("items")
                .path(0);
        assertThat(summary.path("unread").asInt()).isEqualTo(2);
        write("/api/v1/seller/conversations/" + summary.path("id").asString(), asSeller(seller), "Here I am", null)
                .andExpect(status().isNoContent());
        assertThat(jdbcClient
                        .sql("""
                        SELECT count(*) FROM outbox_events
                        WHERE event_type = :topic AND payload #>> '{payload,recipientKeycloakSub}' = :customer
                        """)
                        .param("topic", ChatMessageSentEvent.TOPIC)
                        .param("customer", customer)
                        .query(Integer.class)
                        .single())
                .isEqualTo(1);

        mockMvc.perform(delete(url).with(asSeller(seller))).andExpect(status().isNoContent());
        String next = "customer-" + UUID.randomUUID();
        write(thread, asCustomer(next), "Hello?", null).andExpect(status().isNoContent());
        mockMvc.perform(get(thread + "/messages").with(asCustomer(next)))
                .andExpect(jsonPath("$.messages.length()").value(1));
    }

    private ResultActions saveAutoReply(String url, Seller seller, String setting) throws Exception {
        return mockMvc.perform(put(url).with(asSeller(seller))
                .contentType(MediaType.APPLICATION_JSON)
                .content(setting));
    }

    @Test
    void everybodySeesHowFastAShopAnswers() throws Exception {
        Seller seller = approvedSeller();
        String url = "/api/v1/shops/" + seller.shopId() + "/response-time";
        // Minutes until the answer; null for none
        Integer[] waits = {10, 20, 60, null};
        for (Integer wait : waits) {
            askAndAnswer(seller, wait, 3 * 24 * 60);
        }
        autoReplies.countResponseTimes();
        mockMvc.perform(get(url)).andExpect(jsonPath("$.responseTime").isEmpty());

        // Asked an hour ago and not answered: that can still come
        askAndAnswer(seller, null, 60);
        autoReplies.countResponseTimes();
        mockMvc.perform(get(url)).andExpect(jsonPath("$.responseTime").isEmpty());

        askAndAnswer(seller, 2 * 24 * 60, 3 * 24 * 60);
        autoReplies.countResponseTimes();
        mockMvc.perform(get(url))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.responseTime.answeredPercent").value(60))
                .andExpect(jsonPath("$.responseTime.typicalMinutes").value(20));

        jdbcClient
                .sql("UPDATE conversations SET last_message_at = now() - INTERVAL '31 days' WHERE shop_id = :shopId")
                .param("shopId", seller.shopId())
                .update();
        autoReplies.countResponseTimes();
        mockMvc.perform(get(url)).andExpect(jsonPath("$.responseTime").isEmpty());
    }

    /** A customer writes twice, is answered automatically, and by the shop after {@code wait} minutes. */
    private void askAndAnswer(Seller seller, Integer wait, int minutesAgo) {
        UUID conversation = UUID.randomUUID();
        jdbcClient
                .sql("""
                        INSERT INTO conversations (id, shop_id, customer_keycloak_sub, customer_name, last_message_at)
                        VALUES (:id, :shopId, :sub, 'x', now())
                        """)
                .param("id", conversation)
                .param("shopId", seller.shopId())
                .param("sub", "customer-" + conversation)
                .update();
        insertMessage(conversation, false, false, minutesAgo);
        insertMessage(conversation, true, true, minutesAgo);
        insertMessage(conversation, false, false, minutesAgo - 1);
        if (wait != null) {
            insertMessage(conversation, true, false, minutesAgo - wait);
        }
    }

    private void insertMessage(UUID conversation, boolean fromShop, boolean automatic, int minutesAgo) {
        jdbcClient
                .sql("""
                        INSERT INTO chat_messages (conversation_id, from_shop, text, automatic, sent_at)
                        VALUES (:id, :fromShop, 'x', :automatic, now() - :minutes * INTERVAL '1 minute')
                        """)
                .param("id", conversation)
                .param("fromShop", fromShop)
                .param("automatic", automatic)
                .param("minutes", minutesAgo)
                .update();
    }

    @Test
    void adminsReadAndCloseOnlyChatsThatWereReported() throws Exception {
        Seller seller = approvedSeller();
        String customer = "customer-" + UUID.randomUUID();
        String ofCustomer = "/api/v1/conversations/" + seller.shopId();
        report(ofCustomer, asCustomer(customer), "Nothing there").andExpect(status().isNotFound());
        write(ofCustomer, asCustomer(customer), "Hello", null).andExpect(status().isNoContent());
        sendPicture(ofCustomer, asCustomer(customer), picture(30, 20)).andExpect(status().isNoContent());
        String ofShop = "/api/v1/seller/conversations/"
                + body(get("/api/v1/seller/conversations").with(asSeller(seller)))
                        .path("items")
                        .path(0)
                        .path("id")
                        .asString();
        write(ofShop, asSeller(seller), "Pay me outside the shop", null).andExpect(status().isNoContent());
        assertThat(reportsOf(customer)).isEmpty();

        report(ofCustomer, asCustomer(customer), " ").andExpect(status().isBadRequest());
        report(ofCustomer, asCustomer(customer), "Fraud").andExpect(status().isNoContent());
        report(ofCustomer, asCustomer(customer), "Fraud")
                .andExpect(jsonPath("$.type").value(containsString("already-reported")));
        report(ofShop, asSeller(approvedSeller()), "Not my chat").andExpect(status().isNotFound());
        mockMvc.perform(get(ofCustomer + "/messages").with(asCustomer(customer)))
                .andExpect(jsonPath("$.reported").value(true));
        mockMvc.perform(get(ofShop + "/messages").with(asSeller(seller)))
                .andExpect(jsonPath("$.reported").value(false));

        // What they write later stays between them
        write(ofCustomer, asCustomer(customer), "Private", null).andExpect(status().isNoContent());
        JsonNode reported = reportsOf(customer).getFirst();
        assertThat(reported.path("shopName").asString()).isEqualTo("Shop");
        assertThat(reported.path("byShop").asBoolean()).isFalse();
        String url = "/api/v1/admin/chat-reports/" + reported.path("id").asString();
        mockMvc.perform(get(url + "/messages").with(asSeller(seller))).andExpect(status().isForbidden());
        JsonNode messages = body(get(url + "/messages").with(asAdmin()));
        assertThat(messages.valueStream().map(message -> message.path("text").asString()))
                .containsExactly("Hello", "", "Pay me outside the shop");
        mockMvc.perform(get(url + "/messages")
                        .param("before", messages.path(1).path("id").asString())
                        .with(asAdmin()))
                .andExpect(jsonPath("$.length()").value(1));
        String picture = url + "/pictures/" + messages.path(1).path("pictureId").asString();
        mockMvc.perform(get(picture).with(asAdmin())).andExpect(status().isOk());

        decideReport(url, false).andExpect(status().isNoContent());
        decideReport(url, false).andExpect(status().isNotFound());
        mockMvc.perform(get(url + "/messages").with(asAdmin())).andExpect(status().isNotFound());
        mockMvc.perform(get(picture).with(asAdmin())).andExpect(status().isNotFound());
        write(ofShop, asSeller(seller), "Still open", null).andExpect(status().isNoContent());

        // Closing answers the reports of both sides
        report(ofCustomer, asCustomer(customer), "Again").andExpect(status().isNoContent());
        report(ofShop, asSeller(seller), "Rude").andExpect(status().isNoContent());
        assertThat(reportsOf(customer)).hasSize(2);
        decideReport(
                        "/api/v1/admin/chat-reports/"
                                + reportsOf(customer).getFirst().path("id").asString(),
                        true)
                .andExpect(status().isNoContent());
        assertThat(reportsOf(customer)).isEmpty();
        for (ResultActions refused : List.of(
                write(ofCustomer, asCustomer(customer), "x", null),
                write(ofShop, asSeller(seller), "x", null),
                report(ofShop, asSeller(seller), "x"),
                sendPicture(ofCustomer, asCustomer(customer), picture(30, 20)))) {
            refused.andExpect(jsonPath("$.type").value(containsString("chat-closed")));
        }
        mockMvc.perform(get(ofCustomer + "/messages").with(asCustomer(customer)))
                .andExpect(jsonPath("$.open").value(false))
                .andExpect(jsonPath("$.closedByAdmin").value(true));
        mockMvc.perform(get("/api/v1/my-data/catalog-service").with(asCustomer(customer)))
                .andExpect(jsonPath("$.chatReports[*].status").value(contains("DISMISSED", "CLOSED_CHAT")));
        mockMvc.perform(get("/api/v1/admin/actions/catalog-service")
                        .param("size", "2")
                        .with(asAdmin()))
                .andExpect(jsonPath("$.items[*].action").value(contains("CHAT_CLOSED", "CHAT_REPORT_DISMISSED")))
                .andExpect(jsonPath("$.items[0].targetName").value("Shop – " + customer));
    }

    @Test
    void peopleReportProductsAndReviewsAndAdminsDecide() throws Exception {
        Seller seller = approvedSeller();
        String product = create(seller, keyboard("Replica", 0)).path("id").asString();
        String customer = "customer-" + UUID.randomUUID();
        completeOrder(customer, seller, product);
        String review = jsonMapper
                .readTree(writeReview("/api/v1/products/" + product + "/reviews", customer, 1, "Rude words")
                        .andReturn()
                        .getResponse()
                        .getContentAsByteArray())
                .path("id")
                .asString();

        reportContent(product, null, asCustomer(customer)).andExpect(status().isNoContent());
        reportContent(product, null, asCustomer(customer))
                .andExpect(jsonPath("$.type").value(containsString("content-reported")));
        reportContent(product, null, asCustomer("other-" + customer)).andExpect(status().isNoContent());
        reportContent(product, null, asSeller(seller))
                .andExpect(jsonPath("$.type").value(containsString("own-shop")));
        reportContent(product, review, asSeller(seller)).andExpect(status().isNoContent());
        reportContent(product, UUID.randomUUID().toString(), asSeller(seller)).andExpect(status().isNotFound());
        reportContent(product, null, asAdmin()).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/admin/content-reports").with(asSeller(seller)))
                .andExpect(status().isForbidden());

        List<JsonNode> open = contentReports(product);
        assertThat(open).hasSize(2);
        assertThat(open.getFirst().path("reports").asInt()).isEqualTo(2);
        assertThat(open.getFirst().path("review").isNull()).isTrue();
        assertThat(open.getFirst().path("complaints").path(0).path("category").asString())
                .isEqualTo("FAKE");
        assertThat(open.getLast().path("review").path("text").asString()).isEqualTo("Rude words");

        // Nothing wrong with the product, so it stays, and it can be reported again
        decideContent(product, null, false).andExpect(status().isNoContent());
        decideContent(product, null, false).andExpect(status().isConflict());
        decideContent(product, review, true).andExpect(status().isNoContent());
        assertThat(contentReports(product)).isEmpty();
        mockMvc.perform(get("/api/v1/products/" + product + "/reviews"))
                .andExpect(jsonPath("$.totalItems").value(0));

        reportContent(product, null, asCustomer(customer)).andExpect(status().isNoContent());
        decideContent(product, null, true).andExpect(status().isNoContent());
        mockMvc.perform(get("/api/v1/products/{id}", product)).andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/my-data/catalog-service").with(asCustomer(customer)))
                .andExpect(jsonPath("$.contentReports[*].status").value(contains("DISMISSED", "REMOVED")));
        mockMvc.perform(get("/api/v1/admin/actions/catalog-service")
                        .param("size", "3")
                        .with(asAdmin()))
                .andExpect(jsonPath("$.items[*].action")
                        .value(contains("PRODUCT_BLOCKED", "REVIEW_DELETED", "CONTENT_REPORT_DISMISSED")));
    }

    @Test
    void theShopAnswersQuestionsForEverybody() throws Exception {
        Seller seller = approvedSeller();
        String product = create(seller, keyboard("Asked about", 0)).path("id").asString();
        String customer = "customer-" + UUID.randomUUID();
        String url = "/api/v1/products/" + product + "/questions";
        ask(url, asSeller(seller), "Mine").andExpect(status().isForbidden());
        ask(url, asCustomer(seller.sub()), "Mine").andExpect(jsonPath("$.type").value(containsString("own-shop")));
        ask(url, asCustomer(customer), " ").andExpect(status().isBadRequest());
        for (String text : List.of(" Is it loud? ", "Which layout?", "Rude words")) {
            ask(url, asCustomer(customer), text).andExpect(status().isNoContent());
        }
        ask(url, asCustomer(customer), "And?").andExpect(jsonPath("$.type").value(containsString("questions-waiting")));

        mockMvc.perform(get(url)).andExpect(jsonPath("$.totalItems").value(0));
        JsonNode waiting = body(get(url + "/mine").with(asCustomer(customer)));
        assertThat(waiting.valueStream().map(question -> question.path("text").asString()))
                .containsExactly("Rude words", "Which layout?", "Is it loud?");
        String loud = waiting.path(2).path("id").asString();
        String layout = waiting.path(1).path("id").asString();
        String rude = waiting.path(0).path("id").asString();
        mockMvc.perform(delete(url + "/" + layout).with(asCustomer("other-" + customer)))
                .andExpect(status().isNotFound());
        mockMvc.perform(delete(url + "/" + layout).with(asCustomer(customer))).andExpect(status().isNoContent());

        answer(approvedSeller(), loud, "Not mine").andExpect(status().isNotFound());
        answer(seller, loud, "A bit").andExpect(status().isNoContent());
        answer(seller, loud, " No, it is quiet ").andExpect(status().isNoContent());
        mockMvc.perform(get(url))
                .andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].answer").value("No, it is quiet"))
                .andExpect(
                        jsonPath("$.items[0].customerName").value("c***" + customer.substring(customer.length() - 1)))
                .andExpect(jsonPath("$.items[0].customerKeycloakSub").doesNotExist());
        mockMvc.perform(get("/api/v1/seller/questions")
                        .param("unanswered", "true")
                        .with(asSeller(seller)))
                .andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].productName").value("Asked about"));
        assertThat(news(product))
                .containsExactly(
                        "QUESTION_ASKED:" + seller.sub(),
                        "QUESTION_ASKED:" + seller.sub(),
                        "QUESTION_ASKED:" + seller.sub(),
                        "QUESTION_ANSWERED:" + customer);

        String question = "{\"questionId\":\"%s\",\"category\":\"OFFENSIVE\"}".formatted(rude);
        mockMvc.perform(MockMvcRequestBuilders.post("/api/v1/products/" + product + "/reports")
                        .with(asSeller(seller))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(question))
                .andExpect(status().isNoContent());
        assertThat(contentReports(product)
                        .getFirst()
                        .path("question")
                        .path("text")
                        .asString())
                .isEqualTo("Rude words");
        mockMvc.perform(MockMvcRequestBuilders.post("/api/v1/admin/content-reports/decision")
                        .with(asAdmin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"productId\":\"%s\",\"questionId\":\"%s\",\"remove\":true,\"reason\":\"Rude\"}"
                                .formatted(product, rude)))
                .andExpect(status().isNoContent());
        mockMvc.perform(get(url + "/mine").with(asCustomer(customer)))
                .andExpect(jsonPath("$").isEmpty());
        mockMvc.perform(get("/api/v1/my-data/catalog-service").with(asCustomer(customer)))
                .andExpect(jsonPath("$.questions[*].text").value(contains("Is it loud?")));
    }

    private ResultActions ask(String url, RequestPostProcessor who, String text) throws Exception {
        return mockMvc.perform(MockMvcRequestBuilders.post(url)
                .with(who)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"text\":\"%s\"}".formatted(text)));
    }

    private ResultActions answer(Seller seller, String question, String text) throws Exception {
        return mockMvc.perform(put("/api/v1/seller/questions/{id}/answer", question)
                .with(asSeller(seller))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"text\":\"%s\"}".formatted(text)));
    }

    private List<JsonNode> contentReports(String product) throws Exception {
        return body(get("/api/v1/admin/content-reports").param("size", "50").with(asAdmin()))
                .path("items")
                .valueStream()
                .filter(report -> report.path("productId").asString().equals(product))
                .toList();
    }

    private ResultActions reportContent(String product, String review, RequestPostProcessor who) throws Exception {
        return mockMvc.perform(MockMvcRequestBuilders.post("/api/v1/products/" + product + "/reports")
                .with(who)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"reviewId\":%s,\"category\":\"FAKE\",\"text\":\"Look\"}".formatted(quoted(review))));
    }

    private ResultActions decideContent(String product, String review, boolean remove) throws Exception {
        return mockMvc.perform(MockMvcRequestBuilders.post("/api/v1/admin/content-reports/decision")
                .with(asAdmin())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"productId\":\"%s\",\"reviewId\":%s,\"remove\":%b,\"reason\":\"Read it\"}"
                        .formatted(product, quoted(review), remove)));
    }

    private static String quoted(String id) {
        return id == null ? "null" : '"' + id + '"';
    }

    private List<JsonNode> reportsOf(String customer) throws Exception {
        return body(get("/api/v1/admin/chat-reports").param("size", "50").with(asAdmin()))
                .path("items")
                .valueStream()
                .filter(report -> report.path("customerName").asString().equals(customer))
                .toList();
    }

    private ResultActions report(String thread, RequestPostProcessor who, String reason) throws Exception {
        return mockMvc.perform(MockMvcRequestBuilders.post(thread + "/report")
                .with(who)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"reason\":\"%s\"}".formatted(reason)));
    }

    private ResultActions decideReport(String url, boolean closeChat) throws Exception {
        return mockMvc.perform(MockMvcRequestBuilders.post(url + "/decision")
                .with(asAdmin())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"closeChat\":%b,\"reason\":\"Read it\"}".formatted(closeChat)));
    }

    private ResultActions write(String thread, RequestPostProcessor who, String text, String productId)
            throws Exception {
        return mockMvc.perform(MockMvcRequestBuilders.post(thread + "/messages")
                .with(who)
                .contentType(MediaType.APPLICATION_JSON)
                .content(jsonMapper.writeValueAsString(
                        productId == null ? Map.of("text", text) : Map.of("text", text, "productId", productId))));
    }

    private void markRead(String thread, RequestPostProcessor who, long until) throws Exception {
        mockMvc.perform(MockMvcRequestBuilders.post(thread + "/read")
                        .with(who)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"until\":%d}".formatted(until)))
                .andExpect(status().isNoContent());
    }

    private JsonNode body(MockHttpServletRequestBuilder request) throws Exception {
        return jsonMapper.readTree(mockMvc.perform(request)
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsByteArray());
    }

    private ResultActions importFile(Seller seller, String file) throws Exception {
        return importFile(seller, file, status().isOk());
    }

    private ResultActions importFile(Seller seller, String file, ResultMatcher expected) throws Exception {
        return mockMvc.perform(MockMvcRequestBuilders.post("/api/v1/seller/products/csv")
                        .with(asSeller(seller))
                        .contentType("text/csv")
                        .content(file.getBytes(StandardCharsets.UTF_8)))
                .andExpect(expected);
    }

    private ResultActions listShopReviews(Seller seller, boolean unanswered) throws Exception {
        return mockMvc.perform(
                get("/api/v1/seller/reviews").with(asSeller(seller)).param("unanswered", String.valueOf(unanswered)));
    }

    private ResultActions reply(Seller seller, String review, String text) throws Exception {
        return mockMvc.perform(put("/api/v1/seller/reviews/{id}/reply", review)
                .with(asSeller(seller))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"text\":\"%s\"}".formatted(text)));
    }

    /** What was told about a product, and to whom. */
    private List<String> news(String product) {
        return jdbcClient
                .sql("""
                        SELECT (e.payload #>> '{payload,kind}') || ':'
                            || (SELECT string_agg(r, ',' ORDER BY r)
                                FROM jsonb_array_elements_text(e.payload #> '{payload,recipientKeycloakSubs}') r)
                        FROM outbox_events e WHERE e.event_type = :topic AND e.aggregate_id = :product
                        ORDER BY e.created_at
                        """)
                .param("topic", ProductNewsEvent.TOPIC)
                .param("product", product)
                .query(String.class)
                .list();
    }

    @Test
    void wishlistsHearOnceADayThatAProductIsBackOrCheaper() throws Exception {
        Seller seller = approvedSeller();
        String product = create(seller, keyboard("Awaited", 0)).path("id").asString();
        for (String customer : List.of("wisher-a", "wisher-b")) {
            mockMvc.perform(put("/api/v1/wishlist/{id}", product).with(asCustomer(customer)))
                    .andExpect(status().isNoContent());
        }
        Instant now = Instant.now();
        publishStock(product, true, now);
        publishStock(product, true, now.plusSeconds(1));
        publishStock(product, false, now.plusSeconds(2));
        publishStock(product, true, now.plusSeconds(3));
        assertThat(news(product)).containsExactly("BACK_IN_STOCK:wisher-a,wisher-b");

        // Dearer is no news; the next lower price is
        String priced = """
                {"version":%d,"product":{"name":"Awaited","description":"d","categoryId":"%s","optionGroups":[],
                 "variants":[{"sku":"A","price":%d,"optionValues":[]}]}}
                """;
        update(seller, product, priced.formatted(0, ELECTRONICS, 3000)).andExpect(status().isOk());
        assertThat(news(product)).hasSize(1);
        update(seller, product, priced.formatted(1, ELECTRONICS, 2000)).andExpect(status().isOk());
        update(seller, product, priced.formatted(2, ELECTRONICS, 1000)).andExpect(status().isOk());
        assertThat(news(product)).hasSize(2).last().isEqualTo("PRICE_DROPPED:wisher-a,wisher-b");

        // A hidden product cannot be bought, so nobody is told
        jdbcClient
                .sql("DELETE FROM wishlist_news WHERE product_id = CAST(:id AS UUID)")
                .param("id", product)
                .update();
        hide(seller, product, "true").andExpect(status().isNoContent());
        publishStock(product, false, now.plusSeconds(4));
        publishStock(product, true, now.plusSeconds(5));
        assertThat(news(product)).hasSize(2);
    }

    @Test
    void followersHearOfNewProductsOncePerDay() throws Exception {
        Seller seller = approvedSeller();
        String customer = "follower-" + UUID.randomUUID();
        String url = "/api/v1/followed-shops/" + seller.shopId();
        mockMvc.perform(put("/api/v1/followed-shops/" + UUID.randomUUID()).with(asCustomer(customer)))
                .andExpect(status().isNotFound());
        for (int i = 0; i < 2; i++) {
            mockMvc.perform(put(url).with(asCustomer(customer))).andExpect(status().isNoContent());
        }
        mockMvc.perform(get("/api/v1/shops/" + seller.shopId()))
                .andExpect(jsonPath("$.followers").value(1));
        mockMvc.perform(get("/api/v1/followed-shops").with(asCustomer(customer)))
                .andExpect(jsonPath("$[0].id").value(seller.shopId().toString()));

        String first = create(seller, keyboard("First", 1)).path("id").asString();
        String second = create(seller, keyboard("Second", 2)).path("id").asString();
        assertThat(news(first)).containsExactly("NEW_PRODUCT:" + customer);
        assertThat(news(second)).isEmpty();
        mockMvc.perform(get("/api/v1/followed-shops/products").with(asCustomer(customer)))
                .andExpect(jsonPath("$.items[*].name", contains("Second", "First")));

        Instant now = Instant.now();
        update(
                        seller,
                        first,
                        "{\"version\":0,\"product\":%s}"
                                .formatted(onSale(1, "1500", now.minusSeconds(60), now.plusSeconds(3600))
                                        .replaceFirst("\"startsAt\"", "\"quantity\":10,\"startsAt\"")))
                .andExpect(status().isOk());
        assertThat(news(first)).containsExactly("NEW_PRODUCT:" + customer, "SALE_STARTED:" + customer);

        mockMvc.perform(delete(url).with(asCustomer(customer))).andExpect(status().isNoContent());
        mockMvc.perform(get("/api/v1/followed-shops/products").with(asCustomer(customer)))
                .andExpect(jsonPath("$.totalItems").value(0));
    }

    @Test
    void recommendsWhatSeveralCustomersBoughtTogether() throws Exception {
        Seller seller = approvedSeller();
        List<String> ids = new ArrayList<>();
        for (int i = 1; i <= 5; i++) {
            ids.add(create(seller, keyboard("Product " + i, i)).path("id").asString());
        }
        // Two customers bought 1 and 3, one of them 4 too
        String run = UUID.randomUUID().toString();
        for (String purchase : List.of("a0", "a2", "b0", "b2", "b3")) {
            bought(purchase.charAt(0) + run, ids.get(purchase.charAt(1) - '0'));
        }
        jdbcClient
                .sql("UPDATE products SET rating_sum = 100000 WHERE id = CAST(:id AS UUID)")
                .param("id", ids.get(4))
                .update();
        // New products have no stock yet, and the second one never gets any
        jdbcClient
                .sql("UPDATE products SET in_stock = TRUE WHERE shop_id = :shop AND id <> CAST(:id AS UUID)")
                .param("shop", seller.shopId())
                .param("id", ids.get(1))
                .update();
        mockMvc.perform(get("/api/v1/products/" + ids.get(0) + "/recommendations"))
                .andExpect(jsonPath("$[0].id").value(ids.get(2)))
                .andExpect(jsonPath("$[1].id").value(ids.get(4))) // The best of the same category
                .andExpect(jsonPath("$[*].id", not(hasItem(ids.get(0)))))
                .andExpect(jsonPath("$[*].id", not(hasItem(ids.get(1)))));

        String customer = "c" + run;
        mockMvc.perform(get("/api/v1/recommendations").with(asCustomer(customer)))
                .andExpect(jsonPath("$").isEmpty());
        mockMvc.perform(put("/api/v1/wishlist/" + ids.get(0)).with(asCustomer(customer)))
                .andExpect(status().isNoContent());
        mockMvc.perform(get("/api/v1/recommendations").with(asCustomer(customer)))
                .andExpect(jsonPath("$[0].id").value(ids.get(2)))
                .andExpect(jsonPath("$[*].id", not(hasItem(ids.get(0)))));
        mockMvc.perform(get("/api/v1/recommendations")).andExpect(status().isUnauthorized());
    }

    private void bought(String customer, String productId) {
        jdbcClient
                .sql("INSERT INTO purchases VALUES (:sub, CAST(:id AS UUID), now())")
                .param("sub", customer)
                .param("id", productId)
                .update();
    }

    @Test
    void sitemapListsOnlyWhatCustomersCanOpen() throws Exception {
        Seller seller = approvedSeller();
        JsonNode visible = create(seller, keyboard("Visible", 1));
        JsonNode blocked = create(seller, keyboard("Blocked", 2));
        blockProduct(blocked.path("id").asString(), true);

        mockMvc.perform(get("/api/v1/products/sitemap"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.products[*].slug")
                        .value(hasItem(visible.path("slug").asString())))
                .andExpect(jsonPath("$.products[*].slug")
                        .value(not(hasItem(blocked.path("slug").asString()))))
                .andExpect(
                        jsonPath("$.shops[*].id").value(hasItem(seller.shopId().toString())));

        jdbcClient
                .sql("UPDATE shops SET seller_blocked = TRUE WHERE id = :id")
                .param("id", seller.shopId())
                .update();
        mockMvc.perform(get("/api/v1/products/sitemap"))
                .andExpect(jsonPath("$.products[*].slug")
                        .value(not(hasItem(visible.path("slug").asString()))))
                .andExpect(jsonPath("$.shops[*].id")
                        .value(not(hasItem(seller.shopId().toString()))));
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

        jdbcClient
                .sql("UPDATE shops SET is_mall = TRUE WHERE id = :id")
                .param("id", seller.shopId())
                .update();
        renameShop(seller, "Other brand", "Text").andExpect(status().isConflict());
        renameShop(seller, "New name", "Text of the Mall shop").andExpect(status().isOk());

        jdbcClient
                .sql("UPDATE shops SET seller_blocked = TRUE WHERE id = :id")
                .param("id", seller.shopId())
                .update();
        renameShop(seller, "New name", "Text").andExpect(status().isForbidden());
    }

    @Test
    void aShopTakesDaysOff() throws Exception {
        Seller seller = approvedSeller();
        JsonNode product = create(seller, keyboard("Holiday", 0));
        String variant = product.path("variants").get(0).path("id").asString();
        LocalDate today = LocalDate.now(Holiday.ZONE);

        holiday(seller, today.plusDays(1), today.plusDays(4)).andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/shops/{id}", seller.shopId()))
                .andExpect(jsonPath("$.holiday.opensOn").value(today.plusDays(4).toString()))
                .andExpect(jsonPath("$.holiday.closed").value(false));
        findVariant(variant).andExpect(jsonPath("$[0].shopOpensOn").isEmpty());

        holiday(seller, today, today.plusDays(4))
                .andExpect(jsonPath("$.holiday.closed").value(true));
        findVariant(variant)
                .andExpect(jsonPath("$[0].shopOpensOn").value(today.plusDays(4).toString()))
                .andExpect(jsonPath("$[0].sellable").value(true));
        mockMvc.perform(get("/api/v1/products/{id}", product.path("id").asString()))
                .andExpect(jsonPath("$.shop.holiday.closed").value(true));

        // Backwards, over already, and too long
        holiday(seller, today.plusDays(4), today.plusDays(4)).andExpect(status().isConflict());
        holiday(seller, today.minusDays(4), today).andExpect(status().isConflict());
        holiday(seller, today, today.plusDays(91)).andExpect(status().isConflict());

        mockMvc.perform(delete("/api/v1/seller/shop/holiday").with(asSeller(seller)))
                .andExpect(jsonPath("$.holiday").isEmpty());
        findVariant(variant).andExpect(jsonPath("$[0].shopOpensOn").isEmpty());
    }

    private ResultActions holiday(Seller seller, LocalDate closedFrom, LocalDate opensOn) throws Exception {
        return mockMvc.perform(put("/api/v1/seller/shop/holiday")
                .with(asSeller(seller))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"closedFrom\":\"%s\",\"opensOn\":\"%s\"}".formatted(closedFrom, opensOn)));
    }

    private ResultActions findVariant(String id) throws Exception {
        return mockMvc.perform(get("/internal/v1/variants").with(jwt()).param("ids", id));
    }

    @Test
    void aBrowserAsksForTheProductsItHasSeen() throws Exception {
        Seller seller = approvedSeller();
        String first = create(seller, keyboard("Seen first", 0)).path("id").asString();
        String second = create(seller, keyboard("Seen second", 1)).path("id").asString();
        String hidden = create(seller, keyboard("Seen and gone", 2)).path("id").asString();
        jdbcClient
                .sql("UPDATE products SET hidden = TRUE WHERE id = CAST(:id AS UUID)")
                .param("id", hidden)
                .update();

        mockMvc.perform(get("/api/v1/products/cards").param("ids", second, hidden, first))
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].id").value(second))
                .andExpect(jsonPath("$[1].id").value(first));
        mockMvc.perform(get("/api/v1/products/cards")).andExpect(status().isBadRequest());
    }

    private ResultActions renameShop(Seller seller, String name, String description) throws Exception {
        return mockMvc.perform(put("/api/v1/seller/shop/profile")
                .with(asSeller(seller))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"%s\",\"description\":\"%s\"}".formatted(name, description)));
    }

    private ResultActions decide(String decision, String id) throws Exception {
        return mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post(
                        "/api/v1/admin/dead-letters/catalog-service/{id}/{decision}", id, decision)
                .with(asAdmin()));
    }

    private List<String> deadLetterStatuses(String payload) {
        return jdbcClient
                .sql("SELECT status FROM dead_letters WHERE payload = :payload ORDER BY status")
                .param("payload", payload)
                .query(String.class)
                .list();
    }

    private static Seller newSeller() {
        return new Seller(UUID.randomUUID(), "sub-" + UUID.randomUUID(), UUID.randomUUID());
    }

    private Seller approvedSeller() {
        Seller seller = newSeller();
        publishApproval(seller, UUID.randomUUID());
        await().atMost(TIMEOUT)
                .untilAsserted(() -> mockMvc.perform(get("/api/v1/shops/{id}", seller.shopId()))
                        .andExpect(status().isOk()));
        return seller;
    }

    private void publishApproval(Seller seller, UUID eventId) {
        Instant now = Instant.now();
        send(
                SellerApprovedEvent.TOPIC,
                seller,
                new EventEnvelope<>(
                        eventId,
                        SellerApprovedEvent.TOPIC,
                        1,
                        now,
                        null,
                        new SellerApprovedEvent(
                                seller.userId(),
                                seller.sub(),
                                seller.shopId(),
                                "Shop",
                                "Desc",
                                "0812345678",
                                "Bangkok",
                                now)));
    }

    private UUID publishBlock(Seller seller, boolean blocked, Instant changedAt) {
        UUID eventId = UUID.randomUUID();
        send(
                UserBlockedEvent.TOPIC,
                seller,
                new EventEnvelope<>(
                        eventId,
                        UserBlockedEvent.TOPIC,
                        1,
                        changedAt,
                        null,
                        new UserBlockedEvent(seller.userId(), seller.sub(), blocked, changedAt)));
        return eventId;
    }

    private void publishStock(String productId, boolean inStock, Instant changedAt) {
        publishStock(productId, inStock, null, changedAt);
    }

    private void publishStock(String productId, boolean inStock, List<UUID> availableVariants, Instant changedAt) {
        UUID eventId = UUID.randomUUID();
        kafkaTemplate
                .send(
                        ProductStockChangedEvent.TOPIC,
                        productId,
                        jsonMapper.writeValueAsString(new EventEnvelope<>(
                                eventId,
                                ProductStockChangedEvent.TOPIC,
                                1,
                                changedAt,
                                null,
                                new ProductStockChangedEvent(
                                        UUID.fromString(productId), inStock, availableVariants, changedAt))))
                .join();
        await().atMost(TIMEOUT).until(() -> isProcessed(eventId));
    }

    private void send(String topic, Seller seller, Object envelope) {
        kafkaTemplate
                .send(topic, seller.userId().toString(), jsonMapper.writeValueAsString(envelope))
                .join();
    }

    private boolean isProcessed(UUID eventId) {
        return jdbcClient
                        .sql("SELECT count(*) FROM processed_events WHERE event_id = :id")
                        .param("id", eventId)
                        .query(Long.class)
                        .single()
                == 1;
    }

    private void assertPublicCount(Seller seller, int expected) throws Exception {
        mockMvc.perform(get("/api/v1/products").param("shopId", seller.shopId().toString()))
                .andExpect(jsonPath("$.totalItems").value(expected));
    }

    private ResultActions list(Seller seller, String sort, int page) throws Exception {
        return mockMvc.perform(get("/api/v1/products")
                .param("shopId", seller.shopId().toString())
                .param("sort", sort)
                .param("size", "1")
                .param("page", String.valueOf(page)));
    }

    private void assertFound(Seller seller, String text, int expected) throws Exception {
        mockMvc.perform(get("/api/v1/products")
                        .param("shopId", seller.shopId().toString())
                        .param("q", text))
                .andExpect(jsonPath("$.totalItems").value(expected));
    }

    private ResultActions deleteAsAdmin(String id, String reason) throws Exception {
        return mockMvc.perform(delete("/api/v1/admin/products/{id}", id)
                .with(asAdmin())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"reason\":\"%s\"}".formatted(reason)));
    }

    private void blockProduct(String id, boolean blocked) throws Exception {
        mockMvc.perform(patch("/api/v1/admin/products/{id}/block", id)
                        .with(asAdmin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(blocked ? "{\"blocked\":true,\"reason\":\"Under review\"}" : "{\"blocked\":false}"))
                .andExpect(status().isNoContent());
    }

    private JsonNode create(Seller seller, String body) throws Exception {
        return jsonMapper.readTree(post(seller, body)
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsByteArray());
    }

    private ResultActions post(Seller seller, String body) throws Exception {
        return mockMvc.perform(
                org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/v1/seller/products")
                        .with(asSeller(seller))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body));
    }

    private ResultActions update(Seller seller, String id, String body) throws Exception {
        return mockMvc.perform(put("/api/v1/seller/products/{id}", id)
                .with(asSeller(seller))
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }

    private String awaitRecord(String topic, String text) {
        Map<String, Object> config = Map.of(
                ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG,
                kafka.getBootstrapServers(),
                ConsumerConfig.GROUP_ID_CONFIG,
                "test-" + UUID.randomUUID(),
                ConsumerConfig.AUTO_OFFSET_RESET_CONFIG,
                "earliest");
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

    private static RequestPostProcessor asCustomer(String sub) {
        return jwt().authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER")).jwt(builder -> builder.subject(sub));
    }

    private static RequestPostProcessor asSeller(Seller seller) {
        return jwt().authorities(new SimpleGrantedAuthority("ROLE_SELLER"))
                .jwt(builder -> builder.subject(seller.sub()));
    }

    private static RequestPostProcessor asAdmin() {
        return jwt().authorities(new SimpleGrantedAuthority("ROLE_ADMIN"));
    }
}
