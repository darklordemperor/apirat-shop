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
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.ReactiveJwtDecoder;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.reactive.function.client.WebClientRequestException;

/** How the gateway talks to Keycloak when one of two Keycloaks stops in the middle of an answer. */
class KeycloakClientTest {

    private static final String ISSUER = "http://localhost:8180/realms/apirat-shop";

    private final WebClient client = new GatewayHttpClientConfiguration().keycloakClient();
    private final AtomicInteger asked = new AtomicInteger();
    private volatile int hangUps;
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
                    connection.getInputStream().read(new byte[4096]);
                    if (asked.incrementAndGet() > hangUps) {
                        connection.getOutputStream().write(("HTTP/1.1 200 OK\r\nContent-Type: application/json\r\n"
                                + "Connection: close\r\nContent-Length: " + keys.length() + "\r\n\r\n" + keys)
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

        assertThat(decoder.decode(token("apirat-gateway", ISSUER, later)).block().getSubject()).isEqualTo("somchai");
        for (String wrong : new String[] {
            token("another-app", ISSUER, later),
            token("apirat-gateway", "http://localhost:8180/realms/another", later),
            token("apirat-gateway", ISSUER, Instant.now().minusSeconds(300))
        }) {
            assertThatThrownBy(() -> decoder.decode(wrong).block()).isInstanceOf(JwtException.class);
        }
        assertThat(asked).hasValue(1);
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
                .tokenUri(ISSUER + "/token")
                .issuerUri(ISSUER)
                .jwkSetUri(address())
                .build();
    }

    private String token(String audience, String issuer, Instant expiresAt) throws Exception {
        SignedJWT token = new SignedJWT(
                new JWSHeader.Builder(JWSAlgorithm.RS256).keyID(key.getKeyID()).build(),
                new JWTClaimsSet.Builder().subject("somchai").audience(audience).issuer(issuer)
                        .issueTime(Date.from(expiresAt.minusSeconds(300))).expirationTime(Date.from(expiresAt))
                        .build());
        token.sign(new RSASSASigner(key));
        return token.serialize();
    }
}
