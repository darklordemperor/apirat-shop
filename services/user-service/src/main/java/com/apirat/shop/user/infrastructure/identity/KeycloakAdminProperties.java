package com.apirat.shop.user.infrastructure.identity;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("app.keycloak-admin")
public record KeycloakAdminProperties(
        String baseUrl,
        String realm,
        String clientId,
        String clientSecret
) {
}
