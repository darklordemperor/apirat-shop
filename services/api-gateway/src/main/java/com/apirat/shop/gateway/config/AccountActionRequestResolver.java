package com.apirat.shop.gateway.config;

import com.apirat.shop.gateway.filter.AdminLoginFilter;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.http.HttpCookie;
import org.springframework.http.HttpStatus;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.client.web.server.ServerOAuth2AuthorizationRequestResolver;
import org.springframework.security.oauth2.core.endpoint.OAuth2AuthorizationRequest;
import org.springframework.security.web.server.WebFilterExchange;
import org.springframework.security.web.server.authentication.RedirectServerAuthenticationSuccessHandler;
import org.springframework.security.web.server.authentication.ServerAuthenticationSuccessHandler;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

/**
 * Lets users change how they log in on the pages of Keycloak: {@code /oauth2/authorization/keycloak?action=...} is a
 * login after which Keycloak asks for one thing more. The user then comes back to the page about security. With
 * {@code confirm} it is only the login, for an admin who logged in too long ago to change something.
 */
class AccountActionRequestResolver implements ServerOAuth2AuthorizationRequestResolver {

    static final String ADD_AUTHENTICATOR = "add-authenticator";
    static final String ADD_PASSKEY = "add-passkey";
    static final String REMOVE_AUTHENTICATOR = "remove-authenticator";
    static final String CONFIRM = "confirm";

    private static final String RETURN_PATH = AccountActionRequestResolver.class.getName() + ".returnPath";
    private static final String SECURITY_PAGE = "/security";
    private static final Pattern ADMIN_PAGE = Pattern.compile("/admin(/[a-z-]{1,40})?");
    /** Seconds. After an older login Keycloak asks for the password again: the browser may be open to others. */
    private static final int MAX_LOGIN_AGE = 300;

    private final ServerOAuth2AuthorizationRequestResolver logins;

    AccountActionRequestResolver(ServerOAuth2AuthorizationRequestResolver logins) {
        this.logins = logins;
    }

    @Override
    public Mono<OAuth2AuthorizationRequest> resolve(ServerWebExchange exchange) {
        return logins.resolve(exchange).flatMap(login -> withAction(login, exchange));
    }

    @Override
    public Mono<OAuth2AuthorizationRequest> resolve(ServerWebExchange exchange, String clientRegistrationId) {
        return logins.resolve(exchange, clientRegistrationId).flatMap(login -> withAction(login, exchange));
    }

    /** The user goes on to the shop after a login, or back to where the action was started. */
    static ServerAuthenticationSuccessHandler returnTo(String frontendOrigin) {
        return (WebFilterExchange exchange, Authentication authentication) -> exchange.getExchange()
                .getSession()
                .flatMap(session -> {
                    AdminLoginFilter.forget(session);
                    Object path = session.getAttributes().remove(RETURN_PATH);
                    return new RedirectServerAuthenticationSuccessHandler(
                                    path == null ? frontendOrigin : frontendOrigin + path)
                            .onAuthenticationSuccess(exchange, authentication);
                });
    }

    private static Mono<OAuth2AuthorizationRequest> withAction(
            OAuth2AuthorizationRequest login, ServerWebExchange exchange) {
        boolean confirm = CONFIRM.equals(exchange.getRequest().getQueryParams().getFirst("action"));
        String action = confirm ? null : keycloakAction(exchange.getRequest());
        OAuth2AuthorizationRequest.Builder builder = OAuth2AuthorizationRequest.from(login)
                .additionalParameters(parameters -> parameters.put("ui_locales", language(exchange.getRequest())));
        return exchange.getSession().map(session -> {
            if (confirm) {
                session.getAttributes().put(RETURN_PATH, adminPage(exchange.getRequest()));
                return builder.additionalParameters(parameters -> parameters.put("prompt", "login"))
                        .build();
            }
            if (action == null) {
                // A login that somebody gave up must not decide where the next one leads
                session.getAttributes().remove(RETURN_PATH);
                return builder.build();
            }
            session.getAttributes().put(RETURN_PATH, SECURITY_PAGE);
            return builder.additionalParameters(parameters -> {
                        parameters.put("kc_action", action);
                        parameters.put("max_age", MAX_LOGIN_AGE);
                    })
                    .build();
        });
    }

    /** Nothing but a page of the admins, so that a link cannot lead somewhere else after the login. */
    private static String adminPage(ServerHttpRequest request) {
        String page = request.getQueryParams().getFirst("page");
        return page != null && ADMIN_PAGE.matcher(page).matches() ? page : "/admin";
    }

    /** The website stores what the user chose. */
    private static String language(ServerHttpRequest request) {
        HttpCookie chosen = request.getCookies().getFirst("lang");
        return chosen != null && "en".equals(chosen.getValue()) ? "en" : "th";
    }

    /** Only these: Keycloak has other actions that the shop does not offer. */
    private static String keycloakAction(ServerHttpRequest request) {
        String action = request.getQueryParams().getFirst("action");
        if (action == null) {
            return null;
        }
        return switch (action) {
            case ADD_AUTHENTICATOR -> "CONFIGURE_TOTP";
            case ADD_PASSKEY -> "webauthn-register-passwordless";
            // Keycloak checks that it belongs to the user, and asks once more
            case REMOVE_AUTHENTICATOR -> "delete_credential:" + credential(request);
            default -> throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unknown action");
        };
    }

    private static UUID credential(ServerHttpRequest request) {
        try {
            return UUID.fromString(String.valueOf(request.getQueryParams().getFirst("credential")));
        } catch (IllegalArgumentException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unknown authenticator", ex);
        }
    }
}
