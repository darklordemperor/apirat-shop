package com.apirat.shop.gateway;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.reactive.server.SecurityMockServerConfigurers.csrf;
import static org.springframework.security.test.web.reactive.server.SecurityMockServerConfigurers.mockOidcLogin;
import static org.springframework.security.test.web.reactive.server.SecurityMockServerConfigurers.springSecurity;

import com.apirat.shop.contracts.http.HttpHeaderNames;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.cloud.gateway.route.RouteLocator;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Import;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.reactive.server.WebTestClient;

@SpringBootTest
@ActiveProfiles("local")
@Import(GatewayTestConfiguration.class)
class GatewaySecurityAndRoutingTest {

    @Autowired
    private ApplicationContext applicationContext;

    @Autowired
    private RouteLocator routeLocator;

    private WebTestClient webTestClient;

    @BeforeEach
    void setUp() {
        this.webTestClient = WebTestClient.bindToApplicationContext(applicationContext)
                .apply(springSecurity())
                .configureClient()
                .build();
    }

    @Test
    void loadsDownstreamRoutesForAllFiveServices() {
        var routeIds = routeLocator
                .getRoutes()
                .map(route -> route.getId())
                .collectList()
                .block();

        assertThat(routeIds)
                .contains(
                        "user-service",
                        "catalog-service",
                        "inventory-service",
                        "order-service",
                        "mock-payment-service");
    }

    @Test
    void routesEachPathToExactlyOneService() {
        assertThat(matchingRouteIds("/api/v1/seller/products/views")).containsExactly("catalog-service");
        assertThat(matchingRouteIds("/api/v1/bundles")).containsExactly("order-service");
        assertThat(matchingRouteIds("/api/v1/coupons/offers")).containsExactly("order-service");
        assertThat(matchingRouteIds("/api/v1/banners")).containsExactly("catalog-service");
        assertThat(matchingRouteIds("/api/v1/admin/banners/1")).containsExactly("catalog-service");
        assertThat(matchingRouteIds("/api/v1/admin/search/synonyms")).containsExactly("catalog-service");
        assertThat(matchingRouteIds("/api/v1/seller/bundles")).containsExactly("order-service");
        assertThat(matchingRouteIds("/api/v1/seller/shop")).containsExactly("catalog-service");
        assertThat(matchingRouteIds("/api/v1/seller/questions")).containsExactly("catalog-service");
        assertThat(matchingRouteIds("/api/v1/points")).containsExactly("order-service");
        assertThat(matchingRouteIds("/api/v1/seller/staff")).containsExactly("user-service");
        assertThat(matchingRouteIds("/api/v1/staff-memberships")).containsExactly("user-service");
        assertThat(matchingRouteIds("/api/v1/notifications/unread-count")).containsExactly("user-service");
        assertThat(matchingRouteIds("/api/v1/admin/returns/1/decision")).containsExactly("order-service");
        assertThat(matchingRouteIds("/api/v1/admin/actions/order-service")).containsExactly("order-service");
        assertThat(matchingRouteIds("/api/v1/admin/reviews/1")).containsExactly("catalog-service");
        assertThat(matchingRouteIds("/api/v1/wishlist/product-ids")).containsExactly("catalog-service");
        assertThat(matchingRouteIds("/api/v1/admin/categories")).containsExactly("catalog-service");
        assertThat(matchingRouteIds("/api/v1/admin/chat-reports")).containsExactly("catalog-service");
        assertThat(matchingRouteIds("/api/v1/admin/content-reports/decision")).containsExactly("catalog-service");
        assertThat(matchingRouteIds("/api/v1/inventory/availability")).containsExactly("inventory-service");
        assertThat(matchingRouteIds("/api/v1/cart")).containsExactly("order-service");
        assertThat(matchingRouteIds("/api/v1/checkout")).containsExactly("order-service");
        assertThat(matchingRouteIds("/api/v1/admin/orders")).containsExactly("order-service");
        for (String service : List.of("user-service", "catalog-service", "order-service")) {
            assertThat(matchingRouteIds("/api/v1/admin/overview/" + service)).containsExactly(service);
        }
        assertThat(matchingRouteIds("/api/v1/wallet")).containsExactly("mock-payment-service");
        assertThat(matchingRouteIds("/api/v1/seller/wallet/withdrawals")).containsExactly("mock-payment-service");
        for (String service : List.of(
                "user-service", "catalog-service", "inventory-service", "order-service", "mock-payment-service")) {
            assertThat(matchingRouteIds("/api/v1/my-data/" + service)).containsExactly(service);
        }
        assertThat(matchingRouteIds("/internal/v1/variants")).isEmpty();
    }

    private List<String> matchingRouteIds(String path) {
        var exchange = MockServerWebExchange.from(MockServerHttpRequest.get(path));
        return routeLocator
                .getRoutes()
                .filterWhen(route -> route.getPredicate().apply(exchange))
                .map(route -> route.getId())
                .collectList()
                .block();
    }

    @Test
    void anonymousSessionReturnsUnauthenticatedAndGeneratesRequestId() {
        webTestClient
                .get()
                .uri("/api/v1/auth/session")
                .exchange()
                .expectStatus()
                .isOk()
                .expectHeader()
                .exists(HttpHeaderNames.X_REQUEST_ID)
                .expectBody()
                .jsonPath("$.authenticated")
                .isEqualTo(false);
    }

    @Test
    void authenticatedOidcSessionReturnsProfileAndRolesWithoutTokens() {
        webTestClient
                .mutateWith(mockOidcLogin()
                        .authorities(
                                new SimpleGrantedAuthority("ROLE_CUSTOMER"), new SimpleGrantedAuthority("ROLE_SELLER"))
                        .idToken(token -> token.subject("sub-seller-01")
                                .claim("preferred_username", "seller1")
                                .claim("email", "seller1@apirat.local")
                                .claim("name", "Nicha Merchant")))
                .get()
                .uri("/api/v1/auth/session")
                .header(HttpHeaderNames.X_REQUEST_ID, "req-test-12345678")
                .exchange()
                .expectStatus()
                .isOk()
                .expectHeader()
                .valueEquals(HttpHeaderNames.X_REQUEST_ID, "req-test-12345678")
                .expectBody()
                .jsonPath("$.authenticated")
                .isEqualTo(true)
                .jsonPath("$.user.id")
                .isEqualTo("sub-seller-01")
                .jsonPath("$.user.username")
                .isEqualTo("seller1")
                .jsonPath("$.user.roles")
                .isArray()
                .jsonPath("$.accessToken")
                .doesNotExist();
    }

    @Test
    void aLoginCanAskKeycloakToChangeTheAuthenticatorButNothingElse() {
        assertThat(loginLocation("")).contains("ui_locales=th").doesNotContain("kc_action", "max_age");
        webTestClient
                .get()
                .uri("/oauth2/authorization/keycloak")
                .cookie("lang", "en")
                .exchange()
                .expectHeader()
                .value("Location", location -> assertThat(location).contains("ui_locales=en"));
        assertThat(loginLocation("?action=add-authenticator"))
                .contains("kc_action=CONFIGURE_TOTP", "max_age=300", "code_challenge=");
        assertThat(loginLocation("?action=add-passkey"))
                .contains("kc_action=webauthn-register-passwordless", "max_age=300");
        assertThat(loginLocation("?action=confirm&page=/admin/users"))
                .contains("prompt=login")
                .doesNotContain("kc_action");
        UUID credential = UUID.randomUUID();
        assertThat(loginLocation("?action=remove-authenticator&credential=" + credential))
                .contains("kc_action=delete_credential:" + credential);
        for (String query : List.of(
                "?action=UPDATE_PASSWORD",
                "?action=remove-authenticator",
                "?action=remove-authenticator&credential=x")) {
            webTestClient
                    .get()
                    .uri("/oauth2/authorization/keycloak" + query)
                    .exchange()
                    .expectStatus()
                    .isBadRequest();
        }
    }

    @Test
    void aLoginThatFailsLeadsBackToTheShop() {
        webTestClient
                .get()
                .uri("/login/oauth2/code/keycloak?error=access_denied&state=unknown")
                .exchange()
                .expectStatus()
                .is3xxRedirection()
                .expectHeader()
                .location("http://localhost:4200");
    }

    private String loginLocation(String query) {
        return webTestClient
                .get()
                .uri("/oauth2/authorization/keycloak" + query)
                .exchange()
                .expectStatus()
                .is3xxRedirection()
                .returnResult(Void.class)
                .getResponseHeaders()
                .getFirst("Location");
    }

    @Test
    void logoutRequiresCsrfTokenOnPost() {
        webTestClient
                .mutateWith(mockOidcLogin())
                .post()
                .uri("/api/v1/auth/logout")
                .exchange()
                .expectStatus()
                .isForbidden();

        webTestClient
                .mutateWith(mockOidcLogin())
                .mutateWith(csrf())
                .post()
                .uri("/api/v1/auth/logout")
                .exchange()
                .expectStatus()
                .isNoContent();
    }

    @Test
    void internalPathsAreBlockedAtGatewayEdge() {
        webTestClient
                .mutateWith(mockOidcLogin().authorities(new SimpleGrantedAuthority("ROLE_ADMIN")))
                .get()
                .uri("/internal/v1/inventory/reservations")
                .exchange()
                .expectStatus()
                .isForbidden();
    }
}
