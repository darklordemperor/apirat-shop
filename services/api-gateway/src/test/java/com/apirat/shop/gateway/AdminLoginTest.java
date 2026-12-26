package com.apirat.shop.gateway;

import static org.springframework.security.test.web.reactive.server.SecurityMockServerConfigurers.csrf;
import static org.springframework.security.test.web.reactive.server.SecurityMockServerConfigurers.mockOidcLogin;
import static org.springframework.security.test.web.reactive.server.SecurityMockServerConfigurers.springSecurity;

import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpMethod;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.test.web.reactive.server.SecurityMockServerConfigurers.OidcLoginMutator;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.reactive.server.WebTestClient;

@SpringBootTest
@ActiveProfiles("local")
@Import(GatewayTestConfiguration.class)
class AdminLoginTest {

    private static final String APP = "[{\"id\":\"1\",\"passkey\":false},{\"id\":\"2\",\"passkey\":true}]";
    private static final String ONLY_PASSKEY = "[{\"id\":\"2\",\"passkey\":true}]";

    private static HttpServer userService;
    private static volatile String authenticators;

    @Autowired
    private ApplicationContext applicationContext;

    private WebTestClient client;

    @DynamicPropertySource
    static void services(DynamicPropertyRegistry registry) throws Exception {
        userService = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        userService.createContext("/", exchange -> {
            exchange.sendResponseHeaders(204, -1);
            exchange.close();
        });
        userService.createContext("/api/v1/users/me/authenticators", exchange -> {
            byte[] body = String.valueOf(authenticators).getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(authenticators == null ? 503 : 200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        userService.start();
        registry.add(
                "USER_SERVICE_URI",
                () -> "http://localhost:" + userService.getAddress().getPort());
    }

    @AfterAll
    static void stop() {
        userService.stop(0);
    }

    @BeforeEach
    void setUp() {
        client = WebTestClient.bindToApplicationContext(applicationContext)
                .apply(springSecurity())
                .configureClient()
                .build();
    }

    @Test
    void anAdminNeedsAnAuthenticatorApp() {
        for (String tooLittle : new String[] {"[]", ONLY_PASSKEY}) {
            authenticators = tooLittle;
            send(HttpMethod.GET, Duration.ZERO)
                    .expectStatus()
                    .isForbidden()
                    .expectBody()
                    .jsonPath("$.type")
                    .isEqualTo("https://apirat.local/errors/second-factor-required");
        }
        authenticators = APP;
        send(HttpMethod.GET, Duration.ZERO).expectStatus().isNoContent();
        // Nobody gets in because the check does not work
        authenticators = null;
        send(HttpMethod.GET, Duration.ZERO).expectStatus().isEqualTo(503);
    }

    @Test
    void anAdminChangesNothingLongAfterTheLogin() {
        authenticators = APP;
        send(HttpMethod.GET, Duration.ofHours(3)).expectStatus().isNoContent();
        send(HttpMethod.PATCH, Duration.ofMinutes(29)).expectStatus().isNoContent();
        for (Duration tooLong : new Duration[] {Duration.ofMinutes(31), null}) {
            send(HttpMethod.PATCH, tooLong)
                    .expectStatus()
                    .isForbidden()
                    .expectBody()
                    .jsonPath("$.type")
                    .isEqualTo("https://apirat.local/errors/login-too-old");
        }
    }

    @Test
    void theWebsiteKnowsUntilWhen() {
        Instant loggedInAt = Instant.parse("2026-12-26T10:00:00Z");
        client.mutateWith(admin(loggedInAt))
                .get()
                .uri("/api/v1/auth/session")
                .exchange()
                .expectBody()
                .jsonPath("$.user.confirmedUntil")
                .isEqualTo("2026-12-26T10:30:00Z");
        client.mutateWith(mockOidcLogin().authorities(new SimpleGrantedAuthority("ROLE_SELLER")))
                .get()
                .uri("/api/v1/auth/session")
                .exchange()
                .expectBody()
                .jsonPath("$.user.confirmedUntil")
                .isEmpty();
    }

    private WebTestClient.ResponseSpec send(HttpMethod method, Duration sinceLogin) {
        Instant loggedInAt = sinceLogin == null ? null : Instant.now().minus(sinceLogin);
        return client.mutateWith(admin(loggedInAt))
                .mutateWith(csrf())
                .method(method)
                .uri("/api/v1/admin/users/1/block")
                .exchange();
    }

    /** Null for a login without the time of it. */
    private static OidcLoginMutator admin(Instant loggedInAt) {
        return mockOidcLogin()
                .authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))
                .idToken(token -> {
                    token.subject("admin");
                    if (loggedInAt != null) {
                        token.claim("auth_time", loggedInAt);
                    }
                });
    }
}
