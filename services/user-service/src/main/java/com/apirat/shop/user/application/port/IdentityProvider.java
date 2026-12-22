package com.apirat.shop.user.application.port;

/**
 * Account administration in the external identity provider. Every operation is idempotent, so an
 * admin can safely retry after a partial failure.
 */
public interface IdentityProvider {

    boolean isAdmin(String keycloakSub);

    /** Adds the SELLER role and leaves existing roles (CUSTOMER) untouched. */
    void grantSellerRole(String keycloakSub);

    /** Enables or disables login. Disabling also ends the user's active sessions. */
    void setLoginEnabled(String keycloakSub, boolean enabled);

    class IdentityProviderException extends RuntimeException {

        public IdentityProviderException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
