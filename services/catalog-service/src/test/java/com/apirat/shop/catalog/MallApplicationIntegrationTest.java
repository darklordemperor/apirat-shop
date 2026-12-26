package com.apirat.shop.catalog;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.greaterThanOrEqualTo;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest
@AutoConfigureMockMvc
@Import(CatalogServiceTestConfiguration.class)
class MallApplicationIntegrationTest {

    private static final String MINE = "/api/v1/seller/shop/mall-application";
    private static final String REASON = "{\"reason\":\" Not an official brand \"}";

    private final UUID shopId = UUID.randomUUID();
    private final String seller = "sub-" + shopId;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcClient jdbcClient;

    @Autowired
    private JsonMapper jsonMapper;

    @BeforeEach
    void openShop() {
        jdbcClient
                .sql("""
                        INSERT INTO shops (id, owner_user_id, owner_keycloak_sub, name, description, created_at, updated_at)
                        VALUES (:id, :owner, :sub, 'Shop', 'Desc', now(), now())
                        """)
                .param("id", shopId)
                .param("owner", UUID.randomUUID())
                .param("sub", seller)
                .update();
    }

    @Test
    void approvedShopJoinsTheMallUntilItIsRevoked() throws Exception {
        mine().andExpect(status().isNoContent());
        String id = apply();
        mine().andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.statement").value("Official"));
        submit("Again").andExpect(status().isConflict());
        expectMall(false);
        mockMvc.perform(get("/api/v1/admin/overview/catalog-service").with(admin()))
                .andExpect(jsonPath("$.mallApplications").value(greaterThanOrEqualTo(1)))
                .andExpect(jsonPath("$.newShops").value(greaterThanOrEqualTo(1)))
                .andExpect(jsonPath("$.contentReports").isNumber())
                .andExpect(jsonPath("$.chatReports").isNumber());
        decide(id, "revoke", REASON).andExpect(status().isConflict());
        mockMvc.perform(get("/api/v1/admin/mall-applications")
                        .param("limit", "100")
                        .with(admin()))
                .andExpect(jsonPath("$[?(@.shopId=='%s')].shopName".formatted(shopId))
                        .value("Shop"));

        decide(id, "approve", "")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED"));
        expectMall(true);
        decide(id, "approve", "").andExpect(status().isConflict());
        decide(id, "reject", REASON).andExpect(status().isConflict());
        submit("Again").andExpect(status().isConflict());

        decide(id, "revoke", REASON).andExpect(status().isOk());
        expectMall(false);
        mine().andExpect(jsonPath("$.status").value("REVOKED"))
                .andExpect(jsonPath("$.decisionReason").value("Not an official brand"));
        apply();
        assertThat(jdbcClient
                        .sql("SELECT action FROM admin_actions WHERE target_id = :id ORDER BY created_at")
                        .param("id", shopId)
                        .query(String.class)
                        .list())
                .containsExactly("MALL_APPROVED", "MALL_REVOKED");
    }

    @Test
    void rejectedShopSeesTheReasonAndMayApplyAgain() throws Exception {
        String id = apply();
        decide(id, "reject", "{\"reason\":\" \"}").andExpect(status().isBadRequest());
        decide(id, "reject", REASON).andExpect(status().isOk());
        expectMall(false);
        mine().andExpect(jsonPath("$.status").value("REJECTED"))
                .andExpect(jsonPath("$.decisionReason").value("Not an official brand"));
        apply();
    }

    @Test
    void aBlockedSellerCanNeitherApplyNorBeApproved() throws Exception {
        String id = apply();
        jdbcClient
                .sql("UPDATE shops SET seller_blocked = TRUE WHERE id = :id")
                .param("id", shopId)
                .update();
        decide(id, "approve", "").andExpect(status().isConflict());
        mine().andExpect(jsonPath("$.status").value("PENDING"));
        assertThat(jdbcClient
                        .sql("SELECT is_mall FROM shops WHERE id = :id")
                        .param("id", shopId)
                        .query(Boolean.class)
                        .single())
                .isFalse();

        decide(id, "reject", REASON).andExpect(status().isOk());
        submit("Again").andExpect(status().isForbidden());
    }

    @Test
    void simultaneousRequestsLeaveOneApplication() throws Exception {
        try (var executor = Executors.newFixedThreadPool(6)) {
            List<Callable<Integer>> requests = IntStream.range(0, 6)
                    .<Callable<Integer>>mapToObj(i ->
                            () -> submit("Official").andReturn().getResponse().getStatus())
                    .toList();
            assertThat(executor.invokeAll(requests).stream()
                            .map(result -> result.resultNow())
                            .toList())
                    .containsOnlyOnce(201)
                    .containsOnly(201, 409);
        }
    }

    @Test
    void onlySellersWithAShopApplyAndOnlyAdminsDecide() throws Exception {
        String id = apply();
        mockMvc.perform(post("/api/v1/admin/mall-applications/{id}/approve", id).with(user("SELLER", seller)))
                .andExpect(status().isForbidden());
        mockMvc.perform(get(MINE).with(user("CUSTOMER", seller))).andExpect(status().isForbidden());
        mockMvc.perform(get(MINE).with(user("SELLER", "nobody"))).andExpect(status().isNotFound());
        submit(" ").andExpect(status().isBadRequest());
        decide(UUID.randomUUID().toString(), "approve", "").andExpect(status().isNotFound());
    }

    private void expectMall(boolean mall) throws Exception {
        mockMvc.perform(get("/api/v1/shops/{id}", shopId))
                .andExpect(jsonPath("$.mall").value(mall));
    }

    private ResultActions mine() throws Exception {
        return mockMvc.perform(get(MINE).with(user("SELLER", seller)));
    }

    private ResultActions submit(String statement) throws Exception {
        return mockMvc.perform(post(MINE)
                .with(user("SELLER", seller))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"statement\":\"%s\"}".formatted(statement)));
    }

    private String apply() throws Exception {
        String body = submit(" Official ")
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();
        return jsonMapper.readTree(body).path("id").asString();
    }

    private ResultActions decide(String id, String decision, String body) throws Exception {
        return mockMvc.perform(post("/api/v1/admin/mall-applications/{id}/{decision}", id, decision)
                .with(admin())
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }

    private static RequestPostProcessor admin() {
        return user("ADMIN", "admin");
    }

    private static RequestPostProcessor user(String role, String sub) {
        return jwt().authorities(new SimpleGrantedAuthority("ROLE_" + role)).jwt(builder -> builder.subject(sub));
    }
}
