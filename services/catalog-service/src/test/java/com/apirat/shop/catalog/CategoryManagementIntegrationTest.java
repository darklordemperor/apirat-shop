package com.apirat.shop.catalog;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.endsWith;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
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
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

@SpringBootTest
@AutoConfigureMockMvc
@Import(CatalogServiceTestConfiguration.class)
class CategoryManagementIntegrationTest {

    private static final String PATH = "/api/v1/admin/categories";
    private static final String FASHION = "0193f000-0000-7000-8000-000000000002";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcClient jdbcClient;

    private final String slug = "test-" + UUID.randomUUID();

    /** Other tests count on the categories of the migration. */
    @AfterEach
    void removeCategory() {
        jdbcClient
                .sql(
                        "UPDATE products SET category_id = CAST(:id AS UUID) WHERE category_id IN (SELECT id FROM categories WHERE slug = :slug)")
                .param("id", FASHION)
                .param("slug", slug)
                .update();
        for (String created : List.of(slug + "-below", slug)) {
            jdbcClient
                    .sql("DELETE FROM categories WHERE slug = :slug")
                    .param("slug", created)
                    .update();
        }
    }

    @Test
    void aNewCategoryIsListedLastAndRenamed() throws Exception {
        send(post(PATH), create(slug, " Pets "))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("Pets"));
        send(post(PATH), create(slug, "Again")).andExpect(status().isConflict());
        for (String wrong : List.of("Upper", "two--dashes", "-start", "ไทย", "with space", "")) {
            send(post(PATH), create(wrong, "Name")).andExpect(status().isBadRequest());
        }
        send(post(PATH), create("fine", " ")).andExpect(status().isBadRequest());

        send(patch(PATH + "/{id}", id()), "{\"name\":\"Pets and plants\"}").andExpect(status().isNoContent());
        send(patch(PATH + "/{id}", UUID.randomUUID()), "{\"name\":\"Nothing\"}").andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/categories"))
                .andExpect(jsonPath("$[-1:].name").value(contains("Pets and plants")));
        assertThat(history(id())).containsExactly("CATEGORY_CREATED:Pets", "CATEGORY_RENAMED:Pets");
    }

    @Test
    void categoriesHaveTwoLevels() throws Exception {
        send(post(PATH), create(slug, "Shoes", FASHION))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.parentId").value(FASHION));
        UUID shoes = id();
        // Right after the last one of its main category, not at the end
        mockMvc.perform(get("/api/v1/categories"))
                .andExpect(jsonPath("$[1].id").value(FASHION))
                .andExpect(jsonPath("$[2].slug").value(slug))
                .andExpect(jsonPath("$[2].parentId").value(FASHION));

        send(post(PATH), create(slug + "-below", "Boots", shoes.toString()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.type").value(endsWith("category-levels")));
        send(post(PATH), create(slug + "-below", "Boots", UUID.randomUUID().toString()))
                .andExpect(status().isNotFound());
        send(delete(PATH + "/{id}", FASHION), deletion(shoes, "Unused"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.type").value(endsWith("category-not-empty")));

        move(shoes, null).andExpect(status().isNoContent());
        mockMvc.perform(get("/api/v1/categories"))
                .andExpect(jsonPath("$[-1:].slug").value(contains(slug)));
        send(post(PATH), create(slug + "-below", "Boots", shoes.toString())).andExpect(status().isCreated());
        // One with others below it cannot go down, nor can any go below itself
        move(shoes, FASHION).andExpect(status().isConflict());
        move(shoes, shoes.toString()).andExpect(status().isConflict());
        assertThat(history(shoes)).containsExactly("CATEGORY_CREATED:Shoes", "CATEGORY_MOVED:Shoes");
    }

    private ResultActions move(UUID category, String parent) throws Exception {
        return send(
                put(PATH + "/{id}/parent", category),
                "{\"parentId\":%s}".formatted(parent == null ? null : "\"" + parent + "\""));
    }

    @Test
    void theOrderNamesEveryCategoryOnce() throws Exception {
        List<String> before = ids();
        List<String> reversed = new ArrayList<>(before);
        Collections.reverse(reversed);
        send(put(PATH + "/order"), json(reversed)).andExpect(status().isNoContent());
        assertThat(ids()).isEqualTo(reversed);

        send(put(PATH + "/order"), json(before.subList(1, before.size()))).andExpect(status().isConflict());
        List<String> twice = new ArrayList<>(before);
        twice.set(0, twice.get(1));
        send(put(PATH + "/order"), json(twice)).andExpect(status().isConflict());
        send(put(PATH + "/order"), json(before)).andExpect(status().isNoContent());
        assertThat(ids()).isEqualTo(before);
    }

    @Test
    void theProductsOfADeletedCategoryMove() throws Exception {
        send(post(PATH), create(slug, "Short-lived"));
        UUID category = id();
        UUID product = UUID.randomUUID();
        jdbcClient
                .sql("""
                        INSERT INTO shops (id, owner_user_id, owner_keycloak_sub, name, description, created_at, updated_at)
                        VALUES (:id, :id, :sub, 'Shop', '', now(), now())
                        """)
                .param("id", product)
                .param("sub", product.toString())
                .update();
        jdbcClient
                .sql("""
                        INSERT INTO products (id, shop_id, category_id, slug, name, description, min_price, created_at, updated_at)
                        VALUES (:id, :id, :category, :slug, 'Moved', '', 1, now(), now())
                        """)
                .param("id", product)
                .param("category", category)
                .param("slug", product.toString())
                .update();
        mockMvc.perform(get(PATH).with(as("ADMIN")))
                .andExpect(jsonPath("$[?(@.id=='%s')].products".formatted(category))
                        .value(contains(1)));

        send(delete(PATH + "/{id}", category), deletion(category, "Unused")).andExpect(status().isConflict());
        send(delete(PATH + "/{id}", category), deletion(UUID.randomUUID(), "Unused"))
                .andExpect(status().isNotFound());
        send(delete(PATH + "/{id}", category), deletion(UUID.fromString(FASHION), " "))
                .andExpect(status().isBadRequest());
        send(delete(PATH + "/{id}", category), deletion(UUID.fromString(FASHION), "Unused"))
                .andExpect(status().isNoContent());
        assertThat(jdbcClient
                        .sql("SELECT category_id FROM products WHERE id = :id")
                        .param("id", product)
                        .query(String.class)
                        .single())
                .isEqualTo(FASHION);
        mockMvc.perform(get("/api/v1/categories"))
                .andExpect(jsonPath("$[*].slug").value(not(hasItem(slug))));
        assertThat(history(category)).containsExactly("CATEGORY_CREATED:Short-lived", "CATEGORY_DELETED:Short-lived");
    }

    @Test
    void onlyAdminsManageCategories() throws Exception {
        mockMvc.perform(get(PATH)).andExpect(status().isUnauthorized());
        mockMvc.perform(get(PATH).with(as("SELLER"))).andExpect(status().isForbidden());
        mockMvc.perform(post(PATH)
                        .with(as("SELLER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(create(slug, "Mine")))
                .andExpect(status().isForbidden());
    }

    private ResultActions send(MockHttpServletRequestBuilder request, String body) throws Exception {
        return mockMvc.perform(request.with(as("ADMIN"))
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }

    private UUID id() {
        return jdbcClient
                .sql("SELECT id FROM categories WHERE slug = :slug")
                .param("slug", slug)
                .query(UUID.class)
                .single();
    }

    private List<String> ids() {
        return jdbcClient
                .sql("SELECT CAST(id AS TEXT) FROM categories ORDER BY position")
                .query(String.class)
                .list();
    }

    private List<String> history(UUID category) {
        return jdbcClient.sql("""
                        SELECT action || ':' || target_name FROM admin_actions WHERE target_id = :id ORDER BY created_at
                        """).param("id", category).query(String.class).list();
    }

    private static String create(String slug, String name) {
        return "{\"slug\":\"%s\",\"name\":\"%s\"}".formatted(slug, name);
    }

    private static String create(String slug, String name, String parent) {
        return "{\"slug\":\"%s\",\"name\":\"%s\",\"parentId\":\"%s\"}".formatted(slug, name, parent);
    }

    private static String deletion(UUID target, String reason) {
        return "{\"moveProductsTo\":\"%s\",\"reason\":\"%s\"}".formatted(target, reason);
    }

    private static String json(List<String> ids) {
        return "[\"" + String.join("\",\"", ids) + "\"]";
    }

    private static RequestPostProcessor as(String role) {
        return jwt().authorities(new SimpleGrantedAuthority("ROLE_" + role))
                .jwt(builder -> builder.subject("sub-" + role).claim("preferred_username", role));
    }
}
