package com.apirat.shop.payment;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

/** This service has no URL rule for /api/v1/admin, so the shared controller has to protect itself. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(MockPaymentServiceTestConfiguration.class)
class DeadLetterAccessTest {

    private static final String URL = "/api/v1/admin/dead-letters/mock-payment-service";

    @Autowired
    private MockMvc mockMvc;

    @Test
    void onlyAdminsMayReadAndDecide() throws Exception {
        String replay = URL + "/" + UUID.randomUUID() + "/replay";

        mockMvc.perform(get(URL)).andExpect(status().isUnauthorized());
        mockMvc.perform(get(URL).with(as("SELLER"))).andExpect(status().isForbidden());
        mockMvc.perform(post(replay).with(as("CUSTOMER"))).andExpect(status().isForbidden());

        mockMvc.perform(get(URL).with(as("ADMIN"))).andExpect(status().isOk());
        mockMvc.perform(post(replay).with(as("ADMIN"))).andExpect(status().isNotFound());
    }

    private static RequestPostProcessor as(String role) {
        return jwt().authorities(new SimpleGrantedAuthority("ROLE_" + role));
    }
}
