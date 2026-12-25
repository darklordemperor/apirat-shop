package com.apirat.shop.gateway;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.apirat.shop.gateway.config.GatewayHttpClientConfiguration;
import com.apirat.shop.gateway.config.GatewaySecurityConfiguration;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.client.OAuth2AuthorizationContext;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClient;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.OAuth2AccessToken;
import org.springframework.security.oauth2.core.OAuth2RefreshToken;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.ReactiveJwtDecoder;
import org.springframework.security.web.server.context.WebSessionServerSecurityContextRepository;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.reactive.function.client.WebClientRequestException;
import org.springframework.web.server.ServerWebExchange;

/** How the gateway talks to Keycloak when one of two Keycloaks stops in the middle of an answer. */
class KeycloakClientTest {

    private static final String ISSUER = "http://localhost:8180/realms/apirat-shop";

    private final WebClient client = new GatewayHttpClientConfiguration().keycloakClient();
    private final AtomicInteger asked = new AtomicInteger();
    private volatile int hangUps;
    private volatile String newTokens;
    private RSAKey key;
    private ServerSocket keycloak;

    @BeforeEach
    void startKeycloak() throws Exception {
        key = new RSAKeyGenerator(2048).keyID("key-1").generate();
        String keys = new JWKSet(key).toString();
        keycloak = new ServerSocket(0, 50, InetAddress.getLoopbackAddress());
        Thread.ofVirtual().start(() -> {
            while (!keycloak.isClosed()) {
                try (Socket connection = keycloak.accept()) {
                    byte[] request = new byte[4096];
                    int length = connection.getInputStream().read(request);
                    String answer = new String(request, 0, length, StandardCharsets.UTF_8).startsWith("POST")
                            ? newTokens
                            : keys;
                    if (asked.incrementAndGet() > hangUps) {
                        connection
                                .getOutputStream()
                                .write(("HTTP/1.1 200 OK\r\nContent-Type: application/json\r\n"
                                                + "Connection: close\r\nContent-Length: " + answer.length() + "\r\n\r\n"
                                                + answer)
                                        .getBytes(StandardCharsets.UTF_8));
                    }
                } catch (IOException ex) {
                    // The test is over
                }
            }
        });
    }

    @AfterEach
    void stopKeycloak() throws IOException {
        keycloak.close();
    }

    @Test
    void asksOnceMoreWhenTheConnectionEnds() {
        hangUps = 1;
        assertThat(read()).contains("key-1");
        assertThat(asked).hasValue(2);

        asked.set(0);
        hangUps = 2;
        assertThatThrownBy(this::read).isInstanceOf(WebClientRequestException.class);
        assertThat(asked).hasValue(2);
    }

    @Test
    void acceptsOnlyLoginsForTheShopAndReadsTheKeysOnce() throws Exception {
        ReactiveJwtDecoder decoder =
                new GatewaySecurityConfiguration().loginDecoders(client).createDecoder(registration());
        Instant later = Instant.now().plusSeconds(300);

        assertThat(decoder.decode(token("apirat-gateway", ISSUER, later))
                        .block()
                        .getSubject())
                .isEqualTo("somchai");
        for (String wrong : new String[] {
            token("another-app", ISSUER, later),
            token("apirat-gateway", "http://localhost:8180/realms/another", later),
            token("apirat-gateway", ISSUER, Instant.now().minusSeconds(300))
        }) {
            assertThatThrownBy(() -> decoder.decode(wrong).block()).isInstanceOf(JwtException.class);
        }
        assertThat(asked).hasValue(1);
    }

    /** A token is valid for minutes, and with a new one Spring Security also makes the user in the session anew. */
    @Test
    void customersStayCustomersWhenTheirTokenIsRenewed() throws Exception {
        Instant now = Instant.now();
        GatewaySecurityConfiguration security = new GatewaySecurityConfiguration();
        var roles = Set.of(new SimpleGrantedAuthority("ROLE_CUSTOMER"));
        OidcIdToken login = new OidcIdToken(
                "login",
                now.minusSeconds(600),
                now.minusSeconds(300),
                Map.of("sub", "somchai", "iss", ISSUER, "aud", List.of("apirat-gateway")));
        newTokens = """
                {"access_token":"new","token_type":"Bearer","expires_in":300,"scope":"openid","id_token":"%s"}
                """.strip().formatted(token("apirat-gateway", ISSUER, now.plusSeconds(300)));
        var expired = new OAuth2AuthorizedClient(
                registration(),
                "somchai",
                new OAuth2AccessToken(
                        OAuth2AccessToken.TokenType.BEARER,
                        "old",
                        now.minusSeconds(600),
                        now.minusSeconds(300),
                        Set.of("openid")),
                new OAuth2RefreshToken("refresh", now.minusSeconds(600)));
        ServerWebExchange exchange = MockServerWebExchange.from(MockServerHttpRequest.get("/api/v1/cart"));

        var renewed = security.longerLogins(
                        security.laterTokens(client), security.loginDecoders(client), security.oidcUserService(client))
                .authorize(OAuth2AuthorizationContext.withAuthorizedClient(expired)
                        .principal(new OAuth2AuthenticationToken(new DefaultOidcUser(roles, login), roles, "keycloak"))
                        .build())
                .contextWrite(context -> context.put(ServerWebExchange.class, exchange))
                .block();

        assertThat(renewed.getAccessToken().getTokenValue()).isEqualTo("new");
        assertThat(new WebSessionServerSecurityContextRepository()
                        .load(exchange)
                        .block()
                        .getAuthentication()
                        .getAuthorities())
                .extracting("authority")
                .contains("ROLE_CUSTOMER");
    }

    private String read() {
        return client.get().uri(address()).retrieve().bodyToMono(String.class).block();
    }

    private String address() {
        return "http://localhost:" + keycloak.getLocalPort() + "/certs";
    }

    private ClientRegistration registration() {
        return ClientRegistration.withRegistrationId("keycloak")
                .clientId("apirat-gateway")
                .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
                .redirectUri("{baseUrl}/login/oauth2/code/{registrationId}")
                .authorizationUri(ISSUER + "/auth")
                .tokenUri("http://localhost:" + keycloak.getLocalPort() + "/token")
                .scope("openid")
                .userNameAttributeName("preferred_username")
                .issuerUri(ISSUER)
                .jwkSetUri(address())
                .build();
    }

    private String token(String audience, String issuer, Instant expiresAt) throws Exception {
        SignedJWT token = new SignedJWT(
                new JWSHeader.Builder(JWSAlgorithm.RS256).keyID(key.getKeyID()).build(),
                new JWTClaimsSet.Builder()
                        .subject("somchai")
                        .audience(audience)
                        .issuer(issuer)
                        .claim("preferred_username", "somchai")
                        .claim("realm_access", Map.of("roles", List.of("CUSTOMER")))
                        .issueTime(Date.from(expiresAt.minusSeconds(300)))
                        .expirationTime(Date.from(expiresAt))
                        .build());
        token.sign(new RSASSASigner(key));
        return token.serialize();
    }
}
