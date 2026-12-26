package com.apirat.shop.user.infrastructure.identity;

import com.apirat.shop.contracts.security.ShopRole;
import com.apirat.shop.user.application.port.IdentityProvider;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * Keycloak Admin REST adapter authenticated with a dedicated service account (client credentials)
 * limited to user management.
 */
public class KeycloakIdentityProvider implements IdentityProvider {

    private static final String APP = "otp";
    private static final String PASSKEY = "webauthn-passwordless";
    private static final long TOKEN_EXPIRY_SKEW_SECONDS = 30;
    private static final ParameterizedTypeReference<Map<String, Object>> JSON_OBJECT =
            new ParameterizedTypeReference<>() {};
    private static final ParameterizedTypeReference<List<RoleRepresentation>> ROLE_LIST =
            new ParameterizedTypeReference<>() {};
    private static final ParameterizedTypeReference<List<CredentialRepresentation>> CREDENTIAL_LIST =
            new ParameterizedTypeReference<>() {};

    private final RestClient restClient;
    private final KeycloakAdminProperties properties;
    private final Clock clock;
    private CachedToken cachedToken;

    public KeycloakIdentityProvider(
            RestClient.Builder restClientBuilder, KeycloakAdminProperties properties, Clock clock) {
        this.restClient = restClientBuilder.baseUrl(properties.baseUrl()).build();
        this.properties = properties;
        this.clock = clock;
    }

    @Override
    public boolean isAdmin(String keycloakSub) {
        return hasRole(keycloakSub, ShopRole.ADMIN);
    }

    @Override
    public boolean isSeller(String keycloakSub) {
        return hasRole(keycloakSub, ShopRole.SELLER);
    }

    private boolean hasRole(String keycloakSub, ShopRole wanted) {
        return call("read user roles", () -> {
            // "composite" also returns roles inherited through groups or composite roles
            List<RoleRepresentation> roles = restClient
                    .get()
                    .uri(
                            "/admin/realms/{realm}/users/{id}/role-mappings/realm/composite",
                            properties.realm(),
                            keycloakSub)
                    .header(HttpHeaders.AUTHORIZATION, bearer())
                    .retrieve()
                    .body(ROLE_LIST);
            return roles != null
                    && roles.stream().anyMatch(role -> wanted.name().equals(role.name()));
        });
    }

    @Override
    public void grantSellerRole(String keycloakSub) {
        call("grant SELLER role", () -> {
            RoleRepresentation sellerRole = restClient
                    .get()
                    .uri("/admin/realms/{realm}/roles/{role}", properties.realm(), ShopRole.SELLER.name())
                    .header(HttpHeaders.AUTHORIZATION, bearer())
                    .retrieve()
                    .body(RoleRepresentation.class);
            return restClient
                    .post()
                    .uri("/admin/realms/{realm}/users/{id}/role-mappings/realm", properties.realm(), keycloakSub)
                    .header(HttpHeaders.AUTHORIZATION, bearer())
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(List.of(sellerRole))
                    .retrieve()
                    .toBodilessEntity();
        });
    }

    @Override
    public void setLoginEnabled(String keycloakSub, boolean enabled) {
        call("update login status", () -> {
            // Read-modify-write: PUT replaces the profile, so a partial body could clear other fields
            Map<String, Object> user = restClient
                    .get()
                    .uri("/admin/realms/{realm}/users/{id}", properties.realm(), keycloakSub)
                    .header(HttpHeaders.AUTHORIZATION, bearer())
                    .retrieve()
                    .body(JSON_OBJECT);
            user.put("enabled", enabled);
            restClient
                    .put()
                    .uri("/admin/realms/{realm}/users/{id}", properties.realm(), keycloakSub)
                    .header(HttpHeaders.AUTHORIZATION, bearer())
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(user)
                    .retrieve()
                    .toBodilessEntity();
            if (!enabled) {
                restClient
                        .post()
                        .uri("/admin/realms/{realm}/users/{id}/logout", properties.realm(), keycloakSub)
                        .header(HttpHeaders.AUTHORIZATION, bearer())
                        .retrieve()
                        .toBodilessEntity();
            }
            return null;
        });
    }

    @Override
    public List<Authenticator> findAuthenticators(String keycloakSub) {
        return call("read authenticators", () -> {
            List<CredentialRepresentation> credentials = restClient
                    .get()
                    .uri("/admin/realms/{realm}/users/{id}/credentials", properties.realm(), keycloakSub)
                    .header(HttpHeaders.AUTHORIZATION, bearer())
                    .retrieve()
                    .body(CREDENTIAL_LIST);
            return credentials == null
                    ? List.of()
                    : credentials.stream()
                            .filter(credential -> APP.equals(credential.type()) || PASSKEY.equals(credential.type()))
                            .map(credential -> new Authenticator(
                                    credential.id(),
                                    credential.userLabel(),
                                    Instant.ofEpochMilli(credential.createdDate()),
                                    PASSKEY.equals(credential.type())))
                            .toList();
        });
    }

    @Override
    public void removeAuthenticators(String keycloakSub) {
        findAuthenticators(keycloakSub)
                .forEach(authenticator -> call(
                        "remove an authenticator",
                        () -> restClient
                                .delete()
                                .uri(
                                        "/admin/realms/{realm}/users/{id}/credentials/{credential}",
                                        properties.realm(),
                                        keycloakSub,
                                        authenticator.id())
                                .header(HttpHeaders.AUTHORIZATION, bearer())
                                .retrieve()
                                .toBodilessEntity()));
    }

    @Override
    public void deleteLogin(String keycloakSub) {
        call("delete a login", () -> {
            try {
                return restClient
                        .delete()
                        .uri("/admin/realms/{realm}/users/{id}", properties.realm(), keycloakSub)
                        .header(HttpHeaders.AUTHORIZATION, bearer())
                        .retrieve()
                        .toBodilessEntity();
            } catch (HttpClientErrorException.NotFound ex) {
                // An earlier attempt got this far
                return null;
            }
        });
    }

    private <T> T call(String operation, Supplier<T> request) {
        try {
            return request.get();
        } catch (RestClientException ex) {
            throw new IdentityProviderException("Identity provider failed to " + operation, ex);
        }
    }

    private synchronized String bearer() {
        Instant now = Instant.now(clock);
        if (cachedToken == null || !now.isBefore(cachedToken.expiresAt())) {
            MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
            form.add("grant_type", "client_credentials");
            form.add("client_id", properties.clientId());
            form.add("client_secret", properties.clientSecret());
            TokenResponse token = restClient
                    .post()
                    .uri("/realms/{realm}/protocol/openid-connect/token", properties.realm())
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .body(form)
                    .retrieve()
                    .body(TokenResponse.class);
            if (token == null || token.accessToken() == null) {
                throw new RestClientException("Token endpoint returned no access token");
            }
            cachedToken = new CachedToken(
                    token.accessToken(), now.plusSeconds(token.expiresIn() - TOKEN_EXPIRY_SKEW_SECONDS));
        }
        return "Bearer " + cachedToken.value();
    }

    private record CachedToken(String value, Instant expiresAt) {}

    record TokenResponse(
            @JsonProperty("access_token") String accessToken,
            @JsonProperty("expires_in") long expiresIn) {}

    record RoleRepresentation(String id, String name) {}

    record CredentialRepresentation(String id, String type, String userLabel, long createdDate) {}
}
