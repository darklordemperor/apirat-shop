package com.apirat.shop.user;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.apirat.shop.contracts.http.HttpHeaderNames;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@SpringBootTest
@AutoConfigureMockMvc
@Import(UserServiceTestConfiguration.class)
class UserServiceIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcClient jdbcClient;

    @Test
    void unauthenticatedRequestToMeReturns401() throws Exception {
        mockMvc.perform(get("/api/v1/users/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().exists(HttpHeaderNames.X_REQUEST_ID));
    }

    @Test
    void authenticatedCustomerAutoProvisionsProfileAndEchoesRequestId() throws Exception {
        mockMvc.perform(get("/api/v1/users/me")
                        .header(HttpHeaderNames.X_REQUEST_ID, "req-user-test-001")
                        .with(jwt()
                                .authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER"))
                                .jwt(builder -> builder
                                        .subject("kc-sub-customer-1")
                                        .claim("preferred_username", "customer1")
                                        .claim("email", "customer1@apirat.local")
                                        .claim("name", "Somchai Buyer"))))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaderNames.X_REQUEST_ID, "req-user-test-001"))
                .andExpect(jsonPath("$.keycloakSub").value("kc-sub-customer-1"))
                .andExpect(jsonPath("$.username").value("customer1"))
                .andExpect(jsonPath("$.blocked").value(false))
                .andExpect(jsonPath("$.roles[0]").value("CUSTOMER"));
    }

    @Test
    void blockedUserIsRejectedWithProblemDetail403() throws Exception {
        mockMvc.perform(get("/api/v1/users/me")
                        .with(jwt()
                                .authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER"))
                                .jwt(builder -> builder
                                        .subject("kc-sub-blocked-1")
                                        .claim("preferred_username", "blockeduser")
                                        .claim("email", "blocked@apirat.local"))))
                .andExpect(status().isOk());

        jdbcClient.sql("UPDATE users SET blocked = TRUE WHERE keycloak_sub = :sub")
                .param("sub", "kc-sub-blocked-1")
                .update();

        mockMvc.perform(get("/api/v1/users/me")
                        .header(HttpHeaderNames.X_REQUEST_ID, "req-blocked-9999")
                        .with(jwt()
                                .authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER"))
                                .jwt(builder -> builder
                                        .subject("kc-sub-blocked-1")
                                        .claim("preferred_username", "blockeduser")
                                        .claim("email", "blocked@apirat.local"))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.title").value("User Blocked"))
                .andExpect(jsonPath("$.requestId").value("req-blocked-9999"));
    }

    @Test
    void adminEndpointEnforcesAdminRole() throws Exception {
        mockMvc.perform(get("/api/v1/admin/users")
                        .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER"))))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/v1/admin/users")
                        .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items").isArray());
    }

    @Test
    void adminFindsUsersByNameOrEmailAndByBlockState() throws Exception {
        for (String name : new String[] {"finder_one", "finderXtwo", "finder_three"}) {
            mockMvc.perform(get("/api/v1/users/me")
                            .with(jwt()
                                    .authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER"))
                                    .jwt(builder -> builder
                                            .subject("kc-" + name)
                                            .claim("preferred_username", name)
                                            .claim("email", name + "@mail.test"))))
                    .andExpect(status().isOk());
        }
        jdbcClient.sql("UPDATE users SET blocked = TRUE WHERE username = 'finder_three'").update();

        search("q", "FINDER", "size", "2")
                .andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.totalItems").value(3))
                .andExpect(jsonPath("$.totalPages").value(2));
        // An underscore is a letter here, not a wildcard
        search("q", "finder_").andExpect(jsonPath("$.totalItems").value(2));
        search("q", "two@mail").andExpect(jsonPath("$.items[0].username").value("finderXtwo"));
        search("q", "finder", "blocked", "true")
                .andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].username").value("finder_three"));
        search("q", "nobody-has-this-name")
                .andExpect(jsonPath("$.items").isEmpty())
                .andExpect(jsonPath("$.totalPages").value(0));
    }

    private ResultActions search(String... params) throws Exception {
        MockHttpServletRequestBuilder request = get("/api/v1/admin/users")
                .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_ADMIN")));
        for (int i = 0; i < params.length; i += 2) {
            request.param(params[i], params[i + 1]);
        }
        return mockMvc.perform(request).andExpect(status().isOk());
    }
}
