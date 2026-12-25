package com.apirat.shop.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.apirat.shop.contracts.events.ChatMessageSentEvent;
import com.apirat.shop.contracts.events.EventEnvelope;
import com.apirat.shop.contracts.events.ShopStaffChangedEvent;
import com.apirat.shop.user.UserServiceTestConfiguration.FakeIdentityProvider;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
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
import org.springframework.test.web.servlet.ResultMatcher;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest
@AutoConfigureMockMvc
@Import(UserServiceTestConfiguration.class)
class ShopStaffIntegrationTest {

    private static final String STAFF = "/api/v1/seller/staff";
    private static final String MEMBERSHIPS = "/api/v1/staff-memberships";

    private final String person = "person-" + UUID.randomUUID();
    private String owner;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcClient jdbcClient;

    @Autowired
    private JsonMapper jsonMapper;

    @Autowired
    private KafkaTemplate<String, String> kafkaTemplate;

    @Autowired
    private FakeIdentityProvider identityProvider;

    @BeforeEach
    void openShop() throws Exception {
        owner = shop();
        signIn(person);
    }

    @Test
    void nobodyHasAccessBeforeAccepting() throws Exception {
        invite(owner, person.toUpperCase(), "ORDERS", "CHAT").andExpect(status().isNoContent());
        mockMvc.perform(get("/api/v1/notifications").with(customer(person)))
                .andExpect(jsonPath("$.items[0].kind").value("STAFF_INVITED"))
                .andExpect(jsonPath("$.items[0].shopName").value("Nicha Tech"));
        assertThat(published()).isEmpty();
        memberships()
                .andExpect(jsonPath("$[0].shopName").value("Nicha Tech"))
                .andExpect(jsonPath("$[0].accepted").value(false))
                .andExpect(jsonPath("$[0].permissions", contains("ORDERS", "CHAT")));

        String id = onlyId();
        accept(id).andExpect(status().isNoContent());
        accept(id).andExpect(status().isNoContent());
        assertThat(published()).containsExactly("[ORDERS, CHAT]");
        change(put(STAFF + "/" + id), seller(owner), "{\"permissions\":[\"PRODUCTS\"]}")
                .andExpect(status().isNoContent());
        mockMvc.perform(get(STAFF).with(seller(owner)))
                .andExpect(jsonPath("$[0].username").value(person))
                .andExpect(jsonPath("$[0].accepted").value(true))
                .andExpect(jsonPath("$[0].permissions", contains("PRODUCTS")));
        mockMvc.perform(delete(STAFF + "/" + id).with(seller(owner))).andExpect(status().isNoContent());
        assertThat(published()).containsExactly("[ORDERS, CHAT]", "[PRODUCTS]", "[]");
        memberships().andExpect(jsonPath("$", hasSize(0)));
    }

    @Test
    void onlyTheTwoOfThemCanTouchIt() throws Exception {
        invite(owner, person, "ORDERS").andExpect(status().isNoContent());
        String id = onlyId();
        String stranger = shop();
        String everything = "{\"permissions\":[\"REPORTS\"]}";
        change(put(STAFF + "/" + id), seller(stranger), everything).andExpect(status().isNotFound());
        mockMvc.perform(delete(STAFF + "/" + id).with(seller(stranger))).andExpect(status().isNotFound());
        mockMvc.perform(post(MEMBERSHIPS + "/" + id + "/accept").with(customer(stranger)))
                .andExpect(status().isNotFound());
        // The owner cannot accept for somebody else, who cannot choose what they may do
        mockMvc.perform(post(MEMBERSHIPS + "/" + id + "/accept").with(seller(owner)))
                .andExpect(status().isNotFound());
        change(put(STAFF + "/" + id), seller(person), everything).andExpect(status().isNotFound());
        change(put(STAFF + "/" + id), customer(person), everything).andExpect(status().isForbidden());
        invite(owner, person).andExpect(status().isBadRequest());

        mockMvc.perform(delete(MEMBERSHIPS + "/" + id).with(customer(person))).andExpect(status().isNoContent());
        assertThat(published()).isEmpty();
    }

    @Test
    void somePeopleCannotBeInvited() throws Exception {
        invite(owner, "nobody-" + UUID.randomUUID(), "CHAT").andExpect(problem("staff-unknown"));
        invite(owner, owner, "CHAT").andExpect(problem("staff-has-duties"));
        invite(owner, person, "CHAT").andExpect(status().isNoContent());
        invite(owner, person, "CHAT").andExpect(problem("staff-already-invited"));

        accept(onlyId()).andExpect(status().isNoContent());
        String another = shop();
        invite(another, person, "CHAT").andExpect(status().isNoContent());
        String second = jdbcClient
                .sql("SELECT id FROM shop_staff WHERE owner_keycloak_sub = :owner")
                .param("owner", another)
                .query(UUID.class)
                .single()
                .toString();
        accept(second).andExpect(problem("staff-elsewhere"));
    }

    @Test
    void accessStopsWhileEitherOfThemIsBlockedAndEndsWithAnOwnShop() throws Exception {
        invite(owner, person, "CHAT").andExpect(status().isNoContent());
        accept(onlyId()).andExpect(status().isNoContent());
        setBlocked(owner, true);
        memberships().andExpect(jsonPath("$", hasSize(0)));
        setBlocked(owner, false);
        setBlocked(person, true);
        setBlocked(person, false);
        assertThat(published()).containsExactly("[CHAT]", "[]", "[CHAT]", "[]", "[CHAT]");

        openShopOf(person);
        assertThat(published()).hasSize(6).endsWith("[]");
        mockMvc.perform(get(STAFF).with(seller(owner))).andExpect(jsonPath("$", hasSize(0)));
    }

    @Test
    void staffHearOfWhatTheyTakeCareOf() throws Exception {
        String cook = "person-" + UUID.randomUUID();
        signIn(cook);
        invite(owner, cook, "PRODUCTS").andExpect(status().isNoContent());
        invite(owner, person, "CHAT").andExpect(status().isNoContent());
        for (UUID id : jdbcClient
                .sql("SELECT id FROM shop_staff WHERE owner_keycloak_sub = :owner")
                .param("owner", owner)
                .query(UUID.class)
                .list()) {
            for (String sub : List.of(person, cook)) {
                mockMvc.perform(post(MEMBERSHIPS + "/" + id + "/accept").with(customer(sub)));
            }
        }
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
                                new ChatMessageSentEvent(owner, false, UUID.randomUUID(), "Shop", Instant.now()))))
                .join();
        await().atMost(Duration.ofSeconds(30))
                .untilAsserted(() ->
                        assertThat(kinds(person)).containsExactlyInAnyOrder("STAFF_INVITED", "CHAT_FROM_CUSTOMER"));
        assertThat(kinds(owner)).contains("CHAT_FROM_CUSTOMER");
        assertThat(kinds(cook)).containsExactly("STAFF_INVITED");
    }

    private List<String> kinds(String sub) {
        return jdbcClient
                .sql("SELECT kind FROM notifications WHERE recipient_keycloak_sub = :sub")
                .param("sub", sub)
                .query(String.class)
                .list();
    }

    /** The permissions in the events about the person, in the order of the events. */
    private List<String> published() {
        return jdbcClient
                .sql("""
                        SELECT payload #>> '{payload,permissions}' FROM outbox_events
                        WHERE event_type = :topic AND payload #>> '{payload,staffKeycloakSub}' = :sub
                        ORDER BY payload #>> '{payload,changedAt}'
                        """)
                .param("topic", ShopStaffChangedEvent.TOPIC)
                .param("sub", person)
                .query(String.class)
                .list()
                .stream()
                .map(permissions -> permissions.replace("\"", ""))
                .toList();
    }

    private String shop() throws Exception {
        String sub = "owner-" + UUID.randomUUID();
        signIn(sub);
        openShopOf(sub);
        return sub;
    }

    private void openShopOf(String sub) throws Exception {
        change(post("/api/v1/seller-applications"), customer(sub), """
                {"shopName":"Nicha Tech","description":"Keyboards","phone":"0812345678","pickupAddress":"Bangkok"}
                """).andExpect(status().isCreated());
        UUID application =
                jdbcClient.sql("""
                        SELECT a.id FROM seller_applications a JOIN users u ON u.id = a.user_id
                        WHERE u.keycloak_sub = :sub
                        """).param("sub", sub).query(UUID.class).single();
        mockMvc.perform(post("/api/v1/admin/seller-applications/{id}/approve", application)
                        .with(as("admin", "ROLE_ADMIN")))
                .andExpect(status().isOk());
        assertThat(identityProvider.sellers).contains(sub);
    }

    private void setBlocked(String sub, boolean blocked) throws Exception {
        UUID id = jdbcClient
                .sql("SELECT id FROM users WHERE keycloak_sub = :sub")
                .param("sub", sub)
                .query(UUID.class)
                .single();
        change(
                        patch("/api/v1/admin/users/{id}/block", id),
                        as("admin", "ROLE_ADMIN"),
                        "{\"blocked\":%s,\"reason\":\"Spam\"}".formatted(blocked))
                .andExpect(status().isOk());
    }

    private void signIn(String sub) throws Exception {
        mockMvc.perform(get("/api/v1/users/me").with(customer(sub))).andExpect(status().isOk());
    }

    private String onlyId() {
        return jdbcClient
                .sql("SELECT id FROM shop_staff WHERE staff_keycloak_sub = :sub")
                .param("sub", person)
                .query(UUID.class)
                .single()
                .toString();
    }

    private ResultActions memberships() throws Exception {
        return mockMvc.perform(get(MEMBERSHIPS).with(customer(person))).andExpect(status().isOk());
    }

    private ResultActions accept(String id) throws Exception {
        return mockMvc.perform(post(MEMBERSHIPS + "/" + id + "/accept").with(customer(person)));
    }

    private ResultActions invite(String shopOwner, String username, String... permissions) throws Exception {
        return change(
                post(STAFF),
                seller(shopOwner),
                jsonMapper.writeValueAsString(Map.of("username", username, "permissions", permissions)));
    }

    private ResultActions change(MockHttpServletRequestBuilder request, RequestPostProcessor who, String body)
            throws Exception {
        return mockMvc.perform(
                request.with(who).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private static ResultMatcher problem(String code) {
        return result -> {
            status().isConflict().match(result);
            jsonPath("$.type").value(containsString(code)).match(result);
        };
    }

    private static RequestPostProcessor seller(String sub) {
        return as(sub, "ROLE_SELLER");
    }

    private static RequestPostProcessor customer(String sub) {
        return as(sub, "ROLE_CUSTOMER");
    }

    private static RequestPostProcessor as(String sub, String authority) {
        return jwt().authorities(new SimpleGrantedAuthority(authority))
                .jwt(builder -> builder.subject(sub).claim("preferred_username", sub));
    }
}
