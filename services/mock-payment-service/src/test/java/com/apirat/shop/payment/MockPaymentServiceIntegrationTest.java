package com.apirat.shop.payment;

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
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

@SpringBootTest
@AutoConfigureMockMvc
@Import(MockPaymentServiceIntegrationTest.PostgresTestConfig.class)
class MockPaymentServiceIntegrationTest {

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

    @Test
    void paymentModesRequiresAuthenticatedCustomerAndEchoesRequestId() throws Exception {
        mockMvc.perform(get("/api/v1/payments/modes"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().exists(HttpHeaderNames.X_REQUEST_ID));

        mockMvc.perform(get("/api/v1/payments/modes")
                        .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER"))))
                .andExpect(status().isOk())
                .andExpect(header().exists(HttpHeaderNames.X_REQUEST_ID))
                .andExpect(jsonPath("$.supportedOutcomes[0]").value("SUCCESS"));
    }
}
