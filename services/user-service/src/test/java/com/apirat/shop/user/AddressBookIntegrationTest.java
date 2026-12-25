package com.apirat.shop.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import java.util.Collections;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@SpringBootTest
@AutoConfigureMockMvc
@Import(UserServiceTestConfiguration.class)
class AddressBookIntegrationTest {

    private static final String BOOK = "/api/v1/users/me/addresses";

    @Autowired
    private MockMvc mockMvc;

    @Test
    void thereIsAlwaysOneDefaultAddress() throws Exception {
        String customer = "sub-" + UUID.randomUUID();
        String home = add(customer, "Home");
        String work = add(customer, "Work");
        String parents = add(customer, "Parents");
        expectBook(customer, "Home", "Parents", "Work");

        send(customer, put(BOOK + "/" + work + "/default")).andExpect(status().isNoContent());
        send(customer, put(BOOK + "/" + work).content(body("Office", "021234567")))
                .andExpect(status().isOk());
        expectBook(customer, "Office", "Parents", "Home");

        send(customer, delete(BOOK + "/" + work)).andExpect(status().isNoContent());
        expectBook(customer, "Parents", "Home");
        send(customer, delete(BOOK + "/" + home)).andExpect(status().isNoContent());
        expectBook(customer, "Parents");
        send(customer, delete(BOOK + "/" + parents)).andExpect(status().isNoContent());
        send(customer, get(BOOK)).andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void addressesOfOthersAreNotFound() throws Exception {
        String id = add("sub-" + UUID.randomUUID(), "Home");
        String other = "sub-" + UUID.randomUUID();
        send(other, put(BOOK + "/" + id).content(body("Mine", "0812345678"))).andExpect(status().isNotFound());
        send(other, put(BOOK + "/" + id + "/default")).andExpect(status().isNotFound());
        send(other, delete(BOOK + "/" + id)).andExpect(status().isNotFound());
        send(other, post(BOOK).content(body("Home", "12345")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.phone").exists());
    }

    @Test
    void twoRequestsAtOnceCannotSaveMoreThanTheLimit() throws Exception {
        String customer = "sub-" + UUID.randomUUID();
        for (int i = 0; i < 9; i++) {
            add(customer, "Address " + i);
        }
        Callable<Integer> adding = () -> send(customer, post(BOOK).content(body("Last", "0812345678")))
                .andReturn()
                .getResponse()
                .getStatus();
        try (var executor = Executors.newFixedThreadPool(2)) {
            var statuses = executor.invokeAll(Collections.nCopies(2, adding)).stream()
                    .map(future -> {
                        try {
                            return future.get();
                        } catch (Exception ex) {
                            throw new IllegalStateException(ex);
                        }
                    })
                    .toList();
            assertThat(statuses).containsExactlyInAnyOrder(201, 409);
        }
        send(customer, get(BOOK)).andExpect(jsonPath("$.length()").value(10));
    }

    private void expectBook(String customer, String... names) throws Exception {
        send(customer, get(BOOK))
                .andExpect(jsonPath("$[*].recipientName", contains(names)))
                .andExpect(jsonPath("$[0].isDefault").value(true))
                .andExpect(jsonPath("$[?(@.isDefault == true)].recipientName", hasSize(1)));
    }

    private String add(String customer, String name) throws Exception {
        return JsonPath.read(
                send(customer, post(BOOK).content(body(name, "0812345678")))
                        .andExpect(status().isCreated())
                        .andReturn()
                        .getResponse()
                        .getContentAsString(),
                "$.id");
    }

    private ResultActions send(String customer, MockHttpServletRequestBuilder request) throws Exception {
        return mockMvc.perform(request.contentType(MediaType.APPLICATION_JSON)
                .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER"))
                        .jwt(token -> token.subject(customer).claim("preferred_username", customer))));
    }

    private static String body(String name, String phone) {
        return "{\"recipientName\":\"%s\",\"phone\":\"%s\",\"address\":\"1 Main Road\",\"postalCode\":\"10110\"}"
                .formatted(name, phone);
    }
}
