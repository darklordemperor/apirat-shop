package com.apirat.shop.gateway.web;

import com.apirat.shop.contracts.security.ShopRole;
import java.time.Duration;
import java.time.Instant;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.stereotype.Component;

/** An admin can change a lot, and a browser that was left open is not enough for that. */
@Component
public class AdminLogin {

    private final Duration maxAge;

    public AdminLogin(@Value("${app.admin-login-age}") Duration maxAge) {
        this.maxAge = maxAge;
    }

    /** Until when the admin may change something. Null for everybody else. */
    public Instant confirmedUntil(Authentication authentication) {
        boolean admin = authentication.getAuthorities().stream()
                .anyMatch(authority -> ShopRole.ADMIN.asAuthority().equals(authority.getAuthority()));
        if (!admin || !(authentication.getPrincipal() instanceof OidcUser user)) {
            return null;
        }
        // When the password was typed, not when the token was renewed
        Instant loggedInAt = user.getAuthenticatedAt();
        return loggedInAt == null ? Instant.EPOCH : loggedInAt.plus(maxAge);
    }
}
