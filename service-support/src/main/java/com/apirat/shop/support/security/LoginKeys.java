package com.apirat.shop.support.security;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.jwk.source.JWKSource;
import com.nimbusds.jose.jwk.source.JWKSourceBuilder;
import com.nimbusds.jose.proc.JWSVerificationKeySelector;
import com.nimbusds.jose.proc.SecurityContext;
import com.nimbusds.jose.util.DefaultResourceRetriever;
import java.net.MalformedURLException;
import java.net.URI;
import java.time.Duration;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder.JwkSetUriJwtDecoderBuilder;

/**
 * The public keys of Keycloak, which show that a login is real. They are read again every few minutes. While Keycloak
 * does not answer, the ones from before go on working; otherwise everybody would be refused until it is back.
 */
public final class LoginKeys {

    private static final int CONNECT_TIMEOUT_MILLIS = 1_000;
    private static final int READ_TIMEOUT_MILLIS = 2_000;
    private static final long WAIT_FOR_OTHERS_MILLIS = 10_000;

    private LoginKeys() {}

    public static void rememberDuringOutage(
            JwkSetUriJwtDecoderBuilder decoder, String address, Duration readAgainAfter, Duration longestOutage) {
        JWKSource<SecurityContext> keys = keysAt(address, readAgainAfter, longestOutage);
        decoder.jwtProcessorCustomizer(
                processor -> processor.setJWSKeySelector(new JWSVerificationKeySelector<>(JWSAlgorithm.RS256, keys)));
    }

    private static JWKSource<SecurityContext> keysAt(String address, Duration readAgainAfter, Duration longestOutage) {
        try {
            return JWKSourceBuilder.create(
                            URI.create(address).toURL(),
                            new DefaultResourceRetriever(
                                    CONNECT_TIMEOUT_MILLIS,
                                    READ_TIMEOUT_MILLIS,
                                    JWKSourceBuilder.DEFAULT_HTTP_SIZE_LIMIT))
                    .cache(readAgainAfter.toMillis(), WAIT_FOR_OTHERS_MILLIS)
                    .refreshAheadCache(false)
                    // A login with an unknown key makes it read them sooner, but not all the time
                    .rateLimited(readAgainAfter.dividedBy(10).toMillis())
                    .retrying(true)
                    .outageTolerant(longestOutage.toMillis())
                    .build();
        } catch (MalformedURLException ex) {
            throw new IllegalArgumentException("Not an address of keys: " + address, ex);
        }
    }
}
