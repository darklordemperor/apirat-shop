package com.apirat.shop.gateway;

import static org.assertj.core.api.Assertions.assertThat;

import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentLinkedQueue;
import org.junit.jupiter.api.Test;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextImpl;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClient;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.client.registration.ReactiveClientRegistrationRepository;
import org.springframework.security.oauth2.core.OAuth2AccessToken;
import org.springframework.security.oauth2.core.OAuth2RefreshToken;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;
import org.springframework.session.ReactiveSessionRepository;
import org.springframework.session.Session;
import org.springframework.web.reactive.function.client.WebClient;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import reactor.core.publisher.Mono;

/** Two gateways with one Redis, as after a restart or behind a load balancer. */
@Testcontainers
class SharedSessionTest {

    @Container
    private static final GenericContainer<?> REDIS = new GenericContainer<>("redis:8-alpine").withExposedPorts(6379);

    @Test
    void anotherGatewayKnowsTheUserAndTheTokenUntilTheUserLogsOut() throws Exception {
        Queue<String> authorizations = new ConcurrentLinkedQueue<>();
        HttpServer userService = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        userService.createContext("/", exchange -> {
            authorizations.add(String.valueOf(exchange.getRequestHeaders().getFirst("Authorization")));
            exchange.sendResponseHeaders(204, -1);
            exchange.close();
        });
        Queue<String> endedLogins = new ConcurrentLinkedQueue<>();
        userService.createContext("/realms/apirat-shop/protocol/openid-connect/logout", exchange -> {
            endedLogins.add(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            exchange.sendResponseHeaders(204, -1);
            exchange.close();
        });
        userService.start();
        String userServiceUri = "http://localhost:" + userService.getAddress().getPort();

        try (var first = startGateway(userServiceUri);
                var second = startGateway(userServiceUri)) {
            String cookie = logIn(first);
            for (var gateway : List.of(first, second)) {
                assertThat(send(gateway, "/api/v1/auth/session", cookie).getBody())
                        .contains("\"authenticated\":true", "SELLER");
                assertThat(send(gateway, "/api/v1/users/me", cookie).getStatusCode())
                        .isEqualTo(HttpStatus.NO_CONTENT);
            }
            assertThat(authorizations).containsExactly("Bearer the-token", "Bearer the-token");

            var logout = client(first)
                    .post()
                    .uri("/api/v1/auth/logout")
                    .cookie("APIRAT_SESSION", cookie)
                    .cookie("XSRF-TOKEN", "csrf")
                    .header("X-XSRF-TOKEN", "csrf")
                    .retrieve()
                    .toBodilessEntity()
                    .block();
            assertThat(logout.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
            assertThat(endedLogins)
                    .singleElement()
                    .asString()
                    .contains("client_id=apirat-gateway", "refresh_token=the-refresh-token");
            assertThat(send(second, "/api/v1/auth/session", cookie).getBody()).contains("\"authenticated\":false");
            assertThat(send(second, "/api/v1/users/me", cookie).getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        } finally {
            userService.stop(0);
        }
    }

    private static ConfigurableApplicationContext startGateway(String userServiceUri) {
        return new SpringApplicationBuilder(ApiGatewayApplication.class)
                .web(WebApplicationType.REACTIVE)
                .profiles("local")
                .run(
                        "--server.port=0",
                        "--management.server.port=0",
                        "--spring.data.redis.host=" + REDIS.getHost(),
                        "--spring.data.redis.port=" + REDIS.getMappedPort(6379),
                        "--spring.data.redis.password=",
                        "--USER_SERVICE_URI=" + userServiceUri,
                        "--KEYCLOAK_INTERNAL_BASE_URL=" + userServiceUri);
    }

    /** Stores what a login at Keycloak leaves in the session. Returns the value of the session cookie. */
    @SuppressWarnings("unchecked")
    private static <S extends Session> String logIn(ConfigurableApplicationContext gateway) {
        Instant now = Instant.now();
        Instant later = now.plus(Duration.ofHours(1));
        var user = new DefaultOidcUser(
                Set.of(new SimpleGrantedAuthority("ROLE_SELLER")),
                new OidcIdToken(
                        "id-token",
                        now,
                        later,
                        Map.of(
                                "sub",
                                UUID.randomUUID().toString(),
                                "preferred_username",
                                "seller",
                                "realm_access",
                                Map.of("roles", List.of("SELLER")))),
                "preferred_username");
        var registration = gateway.getBean(ReactiveClientRegistrationRepository.class)
                .findByRegistrationId("keycloak")
                .block();
        var token = new OAuth2AccessToken(OAuth2AccessToken.TokenType.BEARER, "the-token", now, later);

        var sessions = (ReactiveSessionRepository<S>) gateway.getBean(ReactiveSessionRepository.class);
        S session = sessions.createSession().block();
        session.setAttribute(
                "SPRING_SECURITY_CONTEXT",
                new SecurityContextImpl(new OAuth2AuthenticationToken(user, user.getAuthorities(), "keycloak")));
        session.setAttribute(
                "org.springframework.security.oauth2.client.web.server.WebSessionServerOAuth2AuthorizedClientRepository"
                        + ".AUTHORIZED_CLIENTS",
                new HashMap<>(Map.of(
                        "keycloak",
                        new OAuth2AuthorizedClient(
                                registration,
                                user.getName(),
                                token,
                                new OAuth2RefreshToken("the-refresh-token", now)))));
        sessions.save(session).block();
        return session.getId();
    }

    private static ResponseEntity<String> send(ConfigurableApplicationContext gateway, String path, String cookie) {
        return client(gateway)
                .get()
                .uri(path)
                .cookie("APIRAT_SESSION", cookie)
                .retrieve()
                .onStatus(status -> true, response -> Mono.empty())
                .toEntity(String.class)
                .block();
    }

    private static WebClient client(ConfigurableApplicationContext gateway) {
        return WebClient.create("http://localhost:" + gateway.getEnvironment().getProperty("local.server.port"));
    }
}
