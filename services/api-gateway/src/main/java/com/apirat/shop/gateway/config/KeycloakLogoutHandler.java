package com.apirat.shop.gateway.config;

import java.time.Duration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClient;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.web.server.ServerOAuth2AuthorizedClientRepository;
import org.springframework.security.web.server.WebFilterExchange;
import org.springframework.security.web.server.authentication.logout.ServerLogoutHandler;
import org.springframework.web.reactive.function.BodyInserters;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;

/**
 * Ends the login at Keycloak too. Without it the next person at the same computer could log in again without a
 * password. The gateway asks Keycloak itself, because the page logs out in the background and cannot follow a redirect
 * to another address.
 */
class KeycloakLogoutHandler implements ServerLogoutHandler {

    private static final Logger LOG = LoggerFactory.getLogger(KeycloakLogoutHandler.class);
    private static final String REGISTRATION = "keycloak";

    private final ServerOAuth2AuthorizedClientRepository authorizedClients;
    private final String logoutUri;
    private final WebClient webClient;

    KeycloakLogoutHandler(
            ServerOAuth2AuthorizedClientRepository authorizedClients, String logoutUri, WebClient webClient) {
        this.authorizedClients = authorizedClients;
        this.logoutUri = logoutUri;
        this.webClient = webClient;
    }

    @Override
    public Mono<Void> logout(WebFilterExchange exchange, Authentication authentication) {
        return authorizedClients
                .<OAuth2AuthorizedClient>loadAuthorizedClient(REGISTRATION, authentication, exchange.getExchange())
                .filter(client -> client.getRefreshToken() != null)
                .flatMap(this::endLogin);
    }

    /** Whoever logs out is logged out of the shop in any case, also while Keycloak does not answer. */
    private Mono<Void> endLogin(OAuth2AuthorizedClient client) {
        ClientRegistration registration = client.getClientRegistration();
        return webClient
                .post()
                .uri(logoutUri)
                .body(BodyInserters.fromFormData("client_id", registration.getClientId())
                        .with("client_secret", registration.getClientSecret())
                        .with("refresh_token", client.getRefreshToken().getTokenValue()))
                .retrieve()
                .toBodilessEntity()
                .timeout(Duration.ofSeconds(3))
                .then()
                .onErrorResume(error -> {
                    LOG.warn("Keycloak did not end a login: {}", error.toString());
                    return Mono.empty();
                });
    }
}
