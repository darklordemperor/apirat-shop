package com.apirat.shop.user.infrastructure.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.apirat.shop.user.application.port.IdentityProvider.Authenticator;
import com.apirat.shop.user.application.port.IdentityProvider.IdentityProviderException;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.ExpectedCount;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

class KeycloakIdentityProviderTest {

    private static final String ADMIN_API = "http://kc/admin/realms/shop";

    private MockRestServiceServer server;
    private KeycloakIdentityProvider identityProvider;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        identityProvider = new KeycloakIdentityProvider(
                builder,
                new KeycloakAdminProperties("http://kc", "shop", "client", "secret"),
                Clock.fixed(Instant.parse("2026-12-22T00:00:00Z"), ZoneOffset.UTC));
        server.expect(requestTo("http://kc/realms/shop/protocol/openid-connect/token"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withSuccess("{\"access_token\":\"tkn\",\"expires_in\":300}", MediaType.APPLICATION_JSON));
    }

    @Test
    void grantsSellerRoleReusingOneToken() {
        server.expect(requestTo(ADMIN_API + "/roles/SELLER"))
                .andExpect(header("Authorization", "Bearer tkn"))
                .andRespond(withSuccess(
                        "{\"id\":\"r1\",\"name\":\"SELLER\",\"composite\":false}", MediaType.APPLICATION_JSON));
        server.expect(requestTo(ADMIN_API + "/users/u1/role-mappings/realm"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(content().json("[{\"id\":\"r1\",\"name\":\"SELLER\"}]"))
                .andRespond(withStatus(HttpStatus.NO_CONTENT));

        identityProvider.grantSellerRole("u1");
        server.verify();
    }

    @Test
    void disablingLoginKeepsProfileAndEndsSessions() {
        server.expect(requestTo(ADMIN_API + "/users/u1"))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess(
                        "{\"id\":\"u1\",\"email\":\"a@b.c\",\"enabled\":true}", MediaType.APPLICATION_JSON));
        server.expect(requestTo(ADMIN_API + "/users/u1"))
                .andExpect(method(HttpMethod.PUT))
                .andExpect(content().json("{\"id\":\"u1\",\"email\":\"a@b.c\",\"enabled\":false}"))
                .andRespond(withStatus(HttpStatus.NO_CONTENT));
        server.expect(requestTo(ADMIN_API + "/users/u1/logout"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withStatus(HttpStatus.NO_CONTENT));

        identityProvider.setLoginEnabled("u1", false);
        server.verify();
    }

    @Test
    void findsAndRemovesOnlyAuthenticators() {
        String credentials = """
                [{"id":"c1","type":"password","createdDate":1},
                 {"id":"c2","type":"otp","userLabel":"Phone","createdDate":1000},
                 {"id":"c3","type":"webauthn-passwordless","userLabel":"Laptop","createdDate":2000}]
                """;
        server.expect(ExpectedCount.twice(), requestTo(ADMIN_API + "/users/u1/credentials"))
                .andRespond(withSuccess(credentials, MediaType.APPLICATION_JSON));
        server.expect(requestTo(ADMIN_API + "/users/u1/credentials/c2"))
                .andExpect(method(HttpMethod.DELETE))
                .andRespond(withStatus(HttpStatus.NO_CONTENT));
        server.expect(requestTo(ADMIN_API + "/users/u1/credentials/c3"))
                .andExpect(method(HttpMethod.DELETE))
                .andRespond(withStatus(HttpStatus.NO_CONTENT));

        assertThat(identityProvider.findAuthenticators("u1"))
                .containsExactly(
                        new Authenticator("c2", "Phone", Instant.ofEpochSecond(1), false),
                        new Authenticator("c3", "Laptop", Instant.ofEpochSecond(2), true));
        identityProvider.removeAuthenticators("u1");
        server.verify();
    }

    @Test
    void deletingALoginTwiceIsFine() {
        server.expect(requestTo(ADMIN_API + "/users/u1"))
                .andExpect(method(HttpMethod.DELETE))
                .andRespond(withStatus(HttpStatus.NO_CONTENT));
        server.expect(requestTo(ADMIN_API + "/users/u1")).andRespond(withStatus(HttpStatus.NOT_FOUND));

        identityProvider.deleteLogin("u1");
        identityProvider.deleteLogin("u1");
        server.verify();
    }

    @Test
    void detectsAdminAndWrapsFailures() {
        server.expect(requestTo(ADMIN_API + "/users/u1/role-mappings/realm/composite"))
                .andRespond(withSuccess("[{\"id\":\"r9\",\"name\":\"ADMIN\"}]", MediaType.APPLICATION_JSON));
        server.expect(requestTo(ADMIN_API + "/users/u2/role-mappings/realm/composite"))
                .andRespond(withServerError());

        assertThat(identityProvider.isAdmin("u1")).isTrue();
        assertThatThrownBy(() -> identityProvider.isAdmin("u2")).isInstanceOf(IdentityProviderException.class);
    }
}
