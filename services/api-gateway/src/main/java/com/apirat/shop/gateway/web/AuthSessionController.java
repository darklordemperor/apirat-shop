package com.apirat.shop.gateway.web;

import com.apirat.shop.contracts.auth.AuthSessionResponse;
import com.apirat.shop.contracts.auth.AuthSessionResponse.SessionUserDto;
import com.apirat.shop.contracts.security.ShopRole;
import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.security.oauth2.core.user.OAuth2User;
import org.springframework.security.web.server.csrf.CsrfToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

@RestController
@RequestMapping("/api/v1/auth")
public class AuthSessionController {

    private final AdminLogin adminLogin;

    public AuthSessionController(AdminLogin adminLogin) {
        this.adminLogin = adminLogin;
    }

    @GetMapping("/csrf")
    public Mono<Map<String, String>> csrf(ServerWebExchange exchange) {
        Mono<CsrfToken> csrfTokenMono = exchange.getAttribute(CsrfToken.class.getName());
        if (csrfTokenMono == null) {
            return Mono.just(Map.of());
        }
        return csrfTokenMono.map(token -> Map.of(
                "headerName", token.getHeaderName(),
                "parameterName", token.getParameterName(),
                "token", token.getToken()));
    }

    @GetMapping("/session")
    public Mono<AuthSessionResponse> session(Mono<Authentication> authenticationMono) {
        return authenticationMono
                .filter(Authentication::isAuthenticated)
                .map(this::toSessionResponse)
                .defaultIfEmpty(AuthSessionResponse.anonymous());
    }

    private AuthSessionResponse toSessionResponse(Authentication authentication) {
        Set<String> roles = authentication.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .filter(auth -> auth.startsWith("ROLE_"))
                .map(auth -> auth.substring("ROLE_".length()))
                .filter(this::isKnownShopRole)
                .collect(Collectors.toCollection(LinkedHashSet::new));

        Instant confirmedUntil = adminLogin.confirmedUntil(authentication);
        Object principal = authentication.getPrincipal();
        if (principal instanceof OidcUser oidcUser) {
            String username =
                    firstNonBlank(oidcUser.getPreferredUsername(), oidcUser.getEmail(), oidcUser.getSubject());
            String displayName = firstNonBlank(oidcUser.getFullName(), username);
            return new AuthSessionResponse(
                    true,
                    new SessionUserDto(
                            oidcUser.getSubject(), username, oidcUser.getEmail(), displayName, roles, confirmedUntil));
        }
        if (principal instanceof OAuth2User oauth2User) {
            String sub = oauth2User.getAttribute("sub");
            String username = firstNonBlank(oauth2User.getAttribute("preferred_username"), oauth2User.getName());
            String email = oauth2User.getAttribute("email");
            String displayName = firstNonBlank(oauth2User.getAttribute("name"), username);
            return new AuthSessionResponse(
                    true,
                    new SessionUserDto(
                            firstNonBlank(sub, oauth2User.getName()),
                            username,
                            email,
                            displayName,
                            roles,
                            confirmedUntil));
        }
        return new AuthSessionResponse(
                true,
                new SessionUserDto(
                        authentication.getName(),
                        authentication.getName(),
                        null,
                        authentication.getName(),
                        roles,
                        confirmedUntil));
    }

    private boolean isKnownShopRole(String roleName) {
        for (ShopRole role : ShopRole.values()) {
            if (role.name().equals(roleName)) {
                return true;
            }
        }
        return false;
    }

    private String firstNonBlank(String... values) {
        for (String value : values) {
            if (value != null && !value.isBlank()) {
                return value;
            }
        }
        return "";
    }
}
