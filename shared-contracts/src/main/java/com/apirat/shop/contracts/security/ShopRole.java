package com.apirat.shop.contracts.security;

/**
 * Canonical Keycloak realm roles used across Apirat Shop.
 */
public enum ShopRole {
    CUSTOMER,
    SELLER,
    ADMIN;

    public String asAuthority() {
        return "ROLE_" + name();
    }
}
