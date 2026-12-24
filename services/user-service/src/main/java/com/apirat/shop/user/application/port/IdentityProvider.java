package com.apirat.shop.user.application.port;

import java.time.Instant;
import java.util.List;

/**
 * Account administration in the external identity provider. Every operation is idempotent, so an
 * admin can safely retry after a partial failure.
 */
public interface IdentityProvider {

    boolean isAdmin(String keycloakSub);

    boolean isSeller(String keycloakSub);

    /** Adds the SELLER role and leaves existing roles (CUSTOMER) untouched. */
    void grantSellerRole(String keycloakSub);

    /** Enables or disables login. Disabling also ends the user's active sessions. */
    void setLoginEnabled(String keycloakSub, boolean enabled);

    /**
     * The authenticator apps that this user needs besides the password, and the passkeys that work instead of it.
     * Without an app, the password is enough.
     */
    List<Authenticator> findAuthenticators(String keycloakSub);

    /** Afterwards the password is enough again. */
    void removeAuthenticators(String keycloakSub);

    /** Deletes the login for good. */
    void deleteLogin(String keycloakSub);

    /** {@code label} is what the user called the device; it can be null. */
    record Authenticator(String id, String label, Instant addedAt, boolean passkey) {
    }

    class IdentityProviderException extends RuntimeException {

        public IdentityProviderException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
