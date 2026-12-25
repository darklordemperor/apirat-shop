package com.apirat.shop.support.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.sun.net.httpserver.HttpServer;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;

class LoginKeysTest {

    private final AtomicInteger asked = new AtomicInteger();
    private RSAKey key;
    private HttpServer keycloak;
    private String address;

    @BeforeEach
    void startKeycloak() throws Exception {
        key = new RSAKeyGenerator(2048).keyID("key-1").generate();
        byte[] keys = new JWKSet(key).toString().getBytes(StandardCharsets.UTF_8);
        keycloak = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        keycloak.createContext("/certs", exchange -> {
            asked.incrementAndGet();
            exchange.sendResponseHeaders(200, keys.length);
            exchange.getResponseBody().write(keys);
            exchange.close();
        });
        keycloak.start();
        address = "http://localhost:" + keycloak.getAddress().getPort() + "/certs";
    }

    @AfterEach
    void stopKeycloak() {
        keycloak.stop(0);
    }

    @Test
    void loginsGoOnWhileKeycloakDoesNotAnswer() throws Exception {
        JwtDecoder decoder = decoder(Duration.ofMillis(20), Duration.ofHours(1));
        String token = tokenOf(key);
        assertEquals("somchai", decoder.decode(token).getSubject());
        assertEquals(1, asked.get());

        keycloak.stop(0);
        Thread.sleep(40);
        assertEquals("somchai", decoder.decode(token).getSubject());

        // The keys are the ones of before, so nobody else can make a login meanwhile
        String forged = tokenOf(new RSAKeyGenerator(2048).keyID("key-1").generate());
        assertThrows(JwtException.class, () -> decoder.decode(forged));
    }

    @Test
    void theKeysAreNotReadForEveryRequestAndNotKeptForever() throws Exception {
        JwtDecoder decoder = decoder(Duration.ofMinutes(5), Duration.ofHours(1));
        String token = tokenOf(key);
        decoder.decode(token);
        decoder.decode(token);
        assertEquals(1, asked.get());

        JwtDecoder forgetful = decoder(Duration.ofMillis(20), Duration.ofMillis(20));
        forgetful.decode(token);
        keycloak.stop(0);
        Thread.sleep(40);
        assertThrows(JwtException.class, () -> forgetful.decode(token));
    }

    private JwtDecoder decoder(Duration readAgainAfter, Duration longestOutage) {
        NimbusJwtDecoder.JwkSetUriJwtDecoderBuilder builder = NimbusJwtDecoder.withJwkSetUri(address);
        LoginKeys.rememberDuringOutage(builder, address, readAgainAfter, longestOutage);
        return builder.build();
    }

    private static String tokenOf(RSAKey signer) throws JOSEException {
        SignedJWT token = new SignedJWT(
                new JWSHeader.Builder(JWSAlgorithm.RS256)
                        .keyID(signer.getKeyID())
                        .build(),
                new JWTClaimsSet.Builder()
                        .subject("somchai")
                        .expirationTime(Date.from(Instant.now().plusSeconds(60)))
                        .build());
        token.sign(new RSASSASigner(signer));
        return token.serialize();
    }
}
