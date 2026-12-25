package com.apirat.shop.payment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;

/** The website checks its types against this file, so it has to say what the service really answers. */
@SpringBootTest(
        properties = {
            "springdoc.use-fqn=true",
            "springdoc.writer-with-order-by-keys=true",
            "springdoc.writer-with-default-pretty-printer=true"
        })
@AutoConfigureMockMvc
@Import(MockPaymentServiceTestConfiguration.class)
class ApiDescriptionTest {

    private static final Path FILE = Path.of("../../openapi/mock-payment-service.json");

    @Autowired
    private MockMvc mockMvc;

    @Test
    void theDescriptionOfTheApiIsUpToDate() throws Exception {
        String now = mockMvc.perform(get("/v3/api-docs"))
                        .andExpect(status().isOk())
                        .andReturn()
                        .getResponse()
                        .getContentAsString(StandardCharsets.UTF_8)
                        .replace("\r\n", "\n")
                + "\n";
        if (Boolean.getBoolean("openapi.update")) {
            Files.createDirectories(FILE.getParent());
            Files.writeString(FILE, now);
        }
        assertThat(now)
                .as("Run: ./mvnw -Dtest=ApiDescriptionTest -Dsurefire.failIfNoSpecifiedTests=false"
                        + " -Dopenapi.update=true verify")
                .isEqualTo(Files.readString(FILE).replace("\r\n", "\n"));
    }
}
