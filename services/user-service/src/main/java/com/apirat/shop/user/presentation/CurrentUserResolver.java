package com.apirat.shop.user.presentation;

import com.apirat.shop.contracts.security.ShopRole;
import com.apirat.shop.user.application.usecase.SyncCurrentUserUseCase;
import com.apirat.shop.user.domain.model.UserAccount;
import java.util.Collection;
import java.util.Map;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Component;

/**
 * Maps the caller's JWT to a provisioned, non-blocked user account.
 */
@Component
public class CurrentUserResolver {

    private final SyncCurrentUserUseCase syncCurrentUserUseCase;

    public CurrentUserResolver(SyncCurrentUserUseCase syncCurrentUserUseCase) {
        this.syncCurrentUserUseCase = syncCurrentUserUseCase;
    }

    public UserAccount requireActive(Jwt jwt) {
        String sub = jwt.getSubject();
        String username = firstNonBlank(jwt.getClaimAsString("preferred_username"), jwt.getClaimAsString("email"), sub);
        String email = firstNonBlank(jwt.getClaimAsString("email"), username + "@apirat.local");
        String displayName = firstNonBlank(jwt.getClaimAsString("name"), username);
        return syncCurrentUserUseCase.syncAndVerifyActive(sub, username, email, displayName, isAdmin(jwt));
    }

    private static boolean isAdmin(Jwt jwt) {
        Map<String, Object> realmAccess = jwt.getClaimAsMap("realm_access");
        return realmAccess != null
                && realmAccess.get("roles") instanceof Collection<?> roles
                && roles.contains(ShopRole.ADMIN.name());
    }

    private static String firstNonBlank(String... values) {
        for (String value : values) {
            if (value != null && !value.isBlank()) {
                return value;
            }
        }
        return "";
    }
}
