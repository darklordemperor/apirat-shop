package com.apirat.shop.gateway;

import static org.assertj.core.api.Assertions.assertThat;

import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.util.List;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.reactive.server.WebTestClient;

@SpringBootTest
@ActiveProfiles("local")
@Import(GatewayTestConfiguration.class)
class CircuitBreakerFilterTest {

    private static int catalogPort;
    private static HttpServer inventory;

    @Autowired
    private ApplicationContext applicationContext;

    private WebTestClient client;

    @DynamicPropertySource
    static void services(DynamicPropertyRegistry registry) throws Exception {
        try (ServerSocket free = new ServerSocket(0)) {
            catalogPort = free.getLocalPort();
        }
        inventory = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        inventory.createContext("/", exchange -> {
            exchange.sendResponseHeaders(500, -1);
            exchange.close();
        });
        inventory.start();
        registry.add("CATALOG_SERVICE_URI", () -> "http://localhost:" + catalogPort);
        registry.add(
                "INVENTORY_SERVICE_URI",
                () -> "http://localhost:" + inventory.getAddress().getPort());
    }

    @BeforeEach
    void setUp() {
        client = WebTestClient.bindToApplicationContext(applicationContext)
                .configureClient()
                .build();
    }

    @Test
    void aServiceThatIsGoneIsNotAskedForAMoment() throws Exception {
        assertThat(statusesOf("/api/v1/categories", 10)).containsOnly(503);

        HttpServer catalog = HttpServer.create(new InetSocketAddress("localhost", catalogPort), 0);
        catalog.createContext("/", exchange -> {
            exchange.sendResponseHeaders(204, -1);
            exchange.close();
        });
        catalog.start();
        try {
            assertThat(statusesOf("/api/v1/categories", 3)).containsOnly(503);
            Thread.sleep(5_100);
            assertThat(statusesOf("/api/v1/categories", 5)).containsOnly(204);
        } finally {
            catalog.stop(0);
        }
    }

    @Test
    void errorsOfOneRequestDoNotStopTheOthers() {
        assertThat(statusesOf("/api/v1/inventory/in-stock", 20)).containsOnly(500);
    }

    private List<Integer> statusesOf(String path, int times) {
        return IntStream.range(0, times)
                .mapToObj(i -> client.get()
                        .uri(path)
                        .exchange()
                        .returnResult(Void.class)
                        .getStatus()
                        .value())
                .toList();
    }
}
