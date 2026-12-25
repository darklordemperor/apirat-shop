package com.apirat.shop.gateway;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalManagementPort;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.reactive.server.WebTestClient;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("local")
@Import(GatewayTestConfiguration.class)
class ManagementPortTest {

    @LocalServerPort
    private int port;

    @LocalManagementPort
    private int managementPort;

    @Test
    void metricsAreOnlyOnThePortThatStaysInside() {
        WebTestClient outside =
                WebTestClient.bindToServer().baseUrl("http://localhost:" + port).build();
        outside.get().uri("/api/v1/auth/session").exchange().expectStatus().isOk();
        outside.get().uri("/actuator/prometheus").exchange().expectStatus().isNotFound();
        outside.get().uri("/actuator/health").exchange().expectStatus().isNotFound();

        WebTestClient inside = WebTestClient.bindToServer()
                .baseUrl("http://localhost:" + managementPort)
                .build();
        inside.get().uri("/actuator/health").exchange().expectStatus().isOk();
        String metrics = inside.get()
                .uri("/actuator/prometheus")
                .exchange()
                .expectStatus()
                .isOk()
                .expectBody(String.class)
                .returnResult()
                .getResponseBody();
        assertThat(metrics).contains("http_server_requests_seconds_bucket", "jvm_memory_used_bytes");
    }
}
