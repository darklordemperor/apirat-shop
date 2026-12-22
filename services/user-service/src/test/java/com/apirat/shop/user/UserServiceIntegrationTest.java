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
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

@SpringBootTest
@AutoConfigureMockMvc
@Import(UserServiceIntegrationTest.PostgresTestConfig.class)
class UserServiceIntegrationTest {

    @TestConfiguration(proxyBeanMethods = false)
    static class PostgresTestConfig {
        @Bean
        @ServiceConnection
        PostgreSQLContainer postgresContainer() {
            return new PostgreSQLContainer(DockerImageName.parse("postgres:18-alpine"));
        }
    }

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
                .andExpect(jsonPath("$").isArray());
    }
}
