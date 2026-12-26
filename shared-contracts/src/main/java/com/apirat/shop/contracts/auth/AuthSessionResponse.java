package com.apirat.shop.contracts.auth;

import java.time.Instant;
import java.util.Set;

/**
 * BFF session payload returned by api-gateway without exposing OAuth2 tokens to the browser.
 */
public record AuthSessionResponse(boolean authenticated, SessionUserDto user) {
    /** {@code confirmedUntil}: until when an admin may change something without a new login. Null for everybody else. */
    public record SessionUserDto(
            String id, String username, String email, String displayName, Set<String> roles, Instant confirmedUntil) {}

    public static AuthSessionResponse anonymous() {
        return new AuthSessionResponse(false, null);
    }
}
