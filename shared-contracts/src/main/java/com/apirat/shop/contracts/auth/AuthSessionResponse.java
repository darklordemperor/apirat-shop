package com.apirat.shop.contracts.auth;

import java.util.Set;

/**
 * BFF session payload returned by api-gateway without exposing OAuth2 tokens to the browser.
 */
public record AuthSessionResponse(
        boolean authenticated,
        SessionUserDto user
) {
    public record SessionUserDto(
            String id,
            String username,
            String email,
            String displayName,
            Set<String> roles
    ) {
    }

    public static AuthSessionResponse anonymous() {
        return new AuthSessionResponse(false, null);
    }
}
