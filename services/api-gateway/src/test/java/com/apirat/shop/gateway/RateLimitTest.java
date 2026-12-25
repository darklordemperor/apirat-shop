package com.apirat.shop.gateway;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.reactive.server.SecurityMockServerConfigurers.mockOidcLogin;
import static org.springframework.security.test.web.reactive.server.SecurityMockServerConfigurers.springSecurity;

import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;
import org.junit.jupiter.api.AfterAll;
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

/** One request per second after the first three, for users and for visitors. */
@SpringBootTest(
        properties = {
            "app.rate-limit.user.per-second=1", "app.rate-limit.user.burst=3",
            "app.rate-limit.visitor.per-second=1", "app.rate-limit.visitor.burst=3"
        })
@ActiveProfiles("local")
@Import(GatewayTestConfiguration.class)
class RateLimitTest {

    private static final int REQUESTS = 8;
    private static HttpServer catalog;

    @Autowired
    private ApplicationContext applicationContext;

    private WebTestClient client;

    @DynamicPropertySource
    static void startCatalog(DynamicPropertyRegistry registry) throws Exception {
        catalog = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        catalog.createContext("/", exchange -> {
            exchange.sendResponseHeaders(204, -1);
            exchange.close();
        });
        catalog.start();
        registry.add(
                "CATALOG_SERVICE_URI",
                () -> "http://localhost:" + catalog.getAddress().getPort());
    }

    @AfterAll
    static void stopCatalog() {
        catalog.stop(0);
    }

    @BeforeEach
    void setUp() {
        client = WebTestClient.bindToApplicationContext(applicationContext)
                .apply(springSecurity())
                .configureClient()
                .build();
    }

    @Test
    void aBusyUserIsStoppedWithoutStoppingOthers() {
        String busy = "busy-" + UUID.randomUUID();
        // At least the first three, and never all: a slow computer may get one or two more
        assertThat(statusesOf(busy, "203.0.113.1")).startsWith(204, 204, 204).contains(429);
        // Another address does not help the same user, and another user at the same address is not affected
        assertThat(statusesOf(busy, "203.0.113.2")).contains(429);
        assertThat(statusesOf("calm-" + UUID.randomUUID(), "203.0.113.1")).startsWith(204, 204, 204);
    }

    @Test
    void visitorsAreCountedByAddress() {
        assertThat(statusesOf(null, "198.51.100.1")).startsWith(204, 204, 204).contains(429);
        assertThat(statusesOf(null, "198.51.100.2")).startsWith(204, 204, 204);
    }

    @Test
    void theWebServerItselfIsNotLimited() {
        assertThat(statusesOf(null, "127.0.0.1")).containsOnly(204);
    }

    private List<Integer> statusesOf(String username, String address) {
        WebTestClient user = username == null
                ? client
                : client.mutateWith(mockOidcLogin()
                        .idToken(token ->
                                token.claim("preferred_username", username).subject(username)));
        return IntStream.range(0, REQUESTS)
                .mapToObj(request -> user.get()
                        .uri("/api/v1/categories")
                        .header("X-Forwarded-For", address)
                        .exchange()
                        .returnResult(Void.class)
                        .getStatus()
                        .value())
                .toList();
    }
}
