package com.apirat.shop.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.greaterThanOrEqualTo;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.apirat.shop.contracts.events.AccountDeletedEvent;
import com.apirat.shop.user.UserServiceTestConfiguration.FakeIdentityProvider;
import com.apirat.shop.user.UserServiceTestConfiguration.FakeOpenBusiness;
import com.apirat.shop.user.application.port.IdentityProvider.Authenticator;
import java.math.BigDecimal;
import java.time.Instant;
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
import org.springframework.test.web.servlet.ResultMatcher;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest
@AutoConfigureMockMvc
@Import(UserServiceTestConfiguration.class)
class AccountIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcClient jdbcClient;

    @Autowired
    private JsonMapper jsonMapper;

    @Autowired
    private FakeIdentityProvider identityProvider;

    @Autowired
    private FakeOpenBusiness openBusiness;

    private final String sub = "leaver-" + UUID.randomUUID();
    private final String username = "somchai-" + UUID.randomUUID();

    @AfterEach
    void nothingOpen() {
        openBusiness.openOrders = 0;
        openBusiness.balance = BigDecimal.ZERO;
        identityProvider.unavailable = false;
    }

    @Test
    void adminsSeeHowManyAccountsThereAre() throws Exception {
        String overview = "/api/v1/admin/overview/user-service";
        mockMvc.perform(get(overview).with(me())).andExpect(status().isForbidden());
        userId();
        mockMvc.perform(get(overview).with(admin()))
                .andExpect(jsonPath("$.users").value(greaterThanOrEqualTo(1)))
                .andExpect(jsonPath("$.newUsers").value(greaterThanOrEqualTo(1)))
                .andExpect(jsonPath("$.sellerApplications").isNumber());
    }

    @Test
    void usersSeeTheirAuthenticatorsAndAnAdminRemovesThoseOfALostPhone() throws Exception {
        identityProvider.authenticators.put(sub, List.of(new Authenticator("c1", "Phone", Instant.EPOCH, true)));
        UUID id = userId();
        mockMvc.perform(get("/api/v1/users/me/authenticators").with(me()))
                .andExpect(jsonPath("$[0].id").value("c1"))
                .andExpect(jsonPath("$[0].label").value("Phone"))
                .andExpect(jsonPath("$[0].passkey").value(true));

        mockMvc.perform(delete("/api/v1/admin/users/{id}/authenticators", id).with(me()))
                .andExpect(status().isForbidden());
        identityProvider.admins.add(sub);
        mockMvc.perform(delete("/api/v1/admin/users/{id}/authenticators", id).with(admin()))
                .andExpect(status().isConflict());
        identityProvider.admins.remove(sub);
        mockMvc.perform(delete("/api/v1/admin/users/{id}/authenticators", id).with(admin()))
                .andExpect(status().isNoContent());
        mockMvc.perform(get("/api/v1/users/me/authenticators").with(me()))
                .andExpect(jsonPath("$").isEmpty());
        assertThat(jdbcClient
                        .sql("SELECT action FROM admin_actions WHERE target_id = :id")
                        .param("id", id)
                        .query(String.class)
                        .list())
                .containsExactly("AUTHENTICATOR_REMOVED");
    }

    @Test
    void aCustomerTakesTheirDataAndLeaves() throws Exception {
        UUID id = userId();
        mockMvc.perform(
                        post("/api/v1/users/me/addresses")
                                .with(me())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        "{\"recipientName\":\"Somchai\",\"phone\":\"0812345678\",\"address\":\"Bangkok\",\"postalCode\":\"10110\"}"))
                .andExpect(status().is2xxSuccessful());
        mockMvc.perform(get("/api/v1/my-data/user-service").with(me()))
                .andExpect(jsonPath("$.profile.username").value(username))
                .andExpect(jsonPath("$.addresses[0].recipient_name").value("Somchai"))
                .andExpect(jsonPath("$.memberships").isEmpty());

        leave("somebody-else", false).andExpect(conflict("username-does-not-match"));
        openBusiness.openOrders = 1;
        leave(username, true).andExpect(conflict("orders-still-open"));
        openBusiness.openOrders = 0;
        openBusiness.balance = BigDecimal.ONE;
        leave(username, false).andExpect(conflict("wallet-not-empty"));
        identityProvider.sellers.add(sub);
        leave(username, true).andExpect(conflict("account-has-duties"));
        identityProvider.sellers.remove(sub);
        identityProvider.unavailable = true;
        leave(username, true).andExpect(status().isServiceUnavailable());
        identityProvider.unavailable = false;
        // Nothing of the failed attempts was saved
        assertThat(countAddresses(id)).isOne();

        leave(username, true).andExpect(status().isNoContent());
        assertThat(identityProvider.deleted).contains(sub);
        assertThat(countAddresses(id)).isZero();
        assertThat(jdbcClient
                        .sql("SELECT username || email || display_name FROM users WHERE id = :id")
                        .param("id", id)
                        .query(String.class)
                        .single())
                .isEqualTo("deleted-" + id);
        assertThat(jdbcClient
                        .sql("SELECT count(*) FROM outbox_events WHERE event_type = :type AND aggregate_id = :id")
                        .param("type", AccountDeletedEvent.TOPIC)
                        .param("id", id.toString())
                        .query(Integer.class)
                        .single())
                .isOne();
        // The token is still valid for some minutes
        mockMvc.perform(get("/api/v1/users/me").with(me())).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/admin/users").param("q", "deleted-" + id).with(admin()))
                .andExpect(jsonPath("$.totalItems").value(0));
    }

    private static ResultMatcher conflict(String code) {
        return result -> {
            status().isConflict().match(result);
            jsonPath("$.type").value(containsString(code)).match(result);
        };
    }

    private ResultActions leave(String typed, boolean giveUpBalance) throws Exception {
        return mockMvc.perform(post("/api/v1/users/me/deletion")
                .with(me())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"username\":\"%s\",\"giveUpBalance\":%s}".formatted(typed, giveUpBalance)));
    }

    private int countAddresses(UUID id) {
        return jdbcClient
                .sql("SELECT count(*) FROM delivery_addresses WHERE user_id = :id")
                .param("id", id)
                .query(Integer.class)
                .single();
    }

    private UUID userId() throws Exception {
        return UUID.fromString(jsonMapper
                .readTree(mockMvc.perform(get("/api/v1/users/me").with(me()))
                        .andReturn()
                        .getResponse()
                        .getContentAsByteArray())
                .path("id")
                .asString());
    }

    private RequestPostProcessor me() {
        return jwt().authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER"))
                .jwt(builder -> builder.subject(sub)
                        .claim("preferred_username", username)
                        .claim("email", username + "@mail.test"));
    }

    private static RequestPostProcessor admin() {
        return jwt().authorities(new SimpleGrantedAuthority("ROLE_ADMIN")).jwt(builder -> builder.subject("admin"));
    }
}
