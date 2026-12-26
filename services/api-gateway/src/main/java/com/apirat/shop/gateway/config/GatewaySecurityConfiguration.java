package com.apirat.shop.gateway.config;

import com.apirat.shop.contracts.security.ShopRole;
import java.time.Duration;
import java.util.Collection;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.annotation.web.reactive.EnableWebFluxSecurity;
import org.springframework.security.config.web.server.ServerHttpSecurity;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.client.RefreshOidcUserReactiveOAuth2AuthorizationSuccessHandler;
import org.springframework.security.oauth2.client.RefreshTokenReactiveOAuth2AuthorizedClientProvider;
import org.springframework.security.oauth2.client.endpoint.OAuth2AuthorizationCodeGrantRequest;
import org.springframework.security.oauth2.client.endpoint.OAuth2RefreshTokenGrantRequest;
import org.springframework.security.oauth2.client.endpoint.ReactiveOAuth2AccessTokenResponseClient;
import org.springframework.security.oauth2.client.endpoint.WebClientReactiveAuthorizationCodeTokenResponseClient;
import org.springframework.security.oauth2.client.endpoint.WebClientReactiveRefreshTokenTokenResponseClient;
import org.springframework.security.oauth2.client.oidc.authentication.OidcIdTokenValidator;
import org.springframework.security.oauth2.client.oidc.authentication.ReactiveOidcIdTokenDecoderFactory;
import org.springframework.security.oauth2.client.oidc.userinfo.OidcReactiveOAuth2UserService;
import org.springframework.security.oauth2.client.oidc.userinfo.OidcUserRequest;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.registration.ReactiveClientRegistrationRepository;
import org.springframework.security.oauth2.client.userinfo.DefaultReactiveOAuth2UserService;
import org.springframework.security.oauth2.client.userinfo.ReactiveOAuth2UserService;
import org.springframework.security.oauth2.client.web.OAuth2AuthorizationRequestCustomizers;
import org.springframework.security.oauth2.client.web.server.DefaultServerOAuth2AuthorizationRequestResolver;
import org.springframework.security.oauth2.client.web.server.ServerOAuth2AuthorizationRequestResolver;
import org.springframework.security.oauth2.client.web.server.ServerOAuth2AuthorizedClientRepository;
import org.springframework.security.oauth2.client.web.server.WebSessionServerOAuth2AuthorizedClientRepository;
import org.springframework.security.oauth2.core.converter.ClaimTypeConverter;
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusReactiveJwtDecoder;
import org.springframework.security.oauth2.jwt.ReactiveJwtDecoder;
import org.springframework.security.oauth2.jwt.ReactiveJwtDecoderFactory;
import org.springframework.security.web.server.SecurityWebFilterChain;
import org.springframework.security.web.server.authentication.HttpStatusServerEntryPoint;
import org.springframework.security.web.server.authentication.RedirectServerAuthenticationFailureHandler;
import org.springframework.security.web.server.authentication.logout.DelegatingServerLogoutHandler;
import org.springframework.security.web.server.authentication.logout.HttpStatusReturningServerLogoutSuccessHandler;
import org.springframework.security.web.server.authentication.logout.SecurityContextServerLogoutHandler;
import org.springframework.security.web.server.csrf.CookieServerCsrfTokenRepository;
import org.springframework.security.web.server.csrf.ServerCsrfTokenRequestAttributeHandler;
import org.springframework.security.web.server.util.matcher.PathPatternParserServerWebExchangeMatcher;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.server.session.CookieWebSessionIdResolver;
import org.springframework.web.server.session.WebSessionIdResolver;

@Configuration
@EnableWebFluxSecurity
public class GatewaySecurityConfiguration {

    @Bean
    public SecurityWebFilterChain securityWebFilterChain(
            ServerHttpSecurity http,
            ReactiveClientRegistrationRepository clientRegistrationRepository,
            ServerOAuth2AuthorizedClientRepository authorizedClientRepository,
            WebClient keycloakClient,
            @Value("${app.frontend-origin:http://localhost:4200}") String frontendOrigin,
            @Value("${app.keycloak-logout-uri}") String keycloakLogoutUri) {
        ServerOAuth2AuthorizationRequestResolver pkceResolver =
                buildPkceAuthorizationRequestResolver(clientRegistrationRepository);

        CookieServerCsrfTokenRepository csrfTokenRepository = CookieServerCsrfTokenRepository.withHttpOnlyFalse();
        csrfTokenRepository.setCookiePath("/");
        ServerCsrfTokenRequestAttributeHandler csrfHandler = new ServerCsrfTokenRequestAttributeHandler();

        return http.oauth2Login(oauth2 -> oauth2.authorizationRequestResolver(
                                new AccountActionRequestResolver(pkceResolver))
                        .authenticationSuccessHandler(AccountActionRequestResolver.returnTo(frontendOrigin))
                        // Also after "cancel" at Keycloak. The page of Spring for this does not exist here
                        .authenticationFailureHandler(new RedirectServerAuthenticationFailureHandler(frontendOrigin)))
                .logout(logout -> logout.requiresLogout(
                                new PathPatternParserServerWebExchangeMatcher("/api/v1/auth/logout", HttpMethod.POST))
                        .logoutHandler(new DelegatingServerLogoutHandler(
                                new KeycloakLogoutHandler(
                                        authorizedClientRepository, keycloakLogoutUri, keycloakClient),
                                new SecurityContextServerLogoutHandler()))
                        .logoutSuccessHandler(new HttpStatusReturningServerLogoutSuccessHandler(HttpStatus.NO_CONTENT)))
                .csrf(csrf -> csrf.csrfTokenRepository(csrfTokenRepository).csrfTokenRequestHandler(csrfHandler))
                .exceptionHandling(exceptions ->
                        exceptions.authenticationEntryPoint(new HttpStatusServerEntryPoint(HttpStatus.UNAUTHORIZED)))
                .authorizeExchange(exchanges -> exchanges
                        .pathMatchers("/internal/**")
                        .denyAll()
                        .pathMatchers(
                                // These exist only on the management port, which stays inside
                                "/actuator/**",
                                "/v3/api-docs/**",
                                "/swagger-ui.html",
                                "/swagger-ui/**",
                                "/webjars/**",
                                "/oauth2/**",
                                "/login/**",
                                "/api/v1/auth/csrf",
                                "/api/v1/auth/session")
                        .permitAll()
                        .pathMatchers(
                                HttpMethod.GET,
                                "/api/v1/products/**",
                                "/api/v1/categories/**",
                                "/api/v1/shops/**",
                                "/api/v1/banners",
                                "/api/v1/bundles",
                                "/api/v1/coupons/offers",
                                "/api/v1/inventory/availability",
                                "/api/v1/inventory/in-stock")
                        .permitAll()
                        .pathMatchers(HttpMethod.POST, "/api/v1/products/*/views", "/api/v1/browser-reports")
                        .permitAll()
                        .pathMatchers("/api/v1/admin/**")
                        .hasRole(ShopRole.ADMIN.name())
                        // Also below /api/v1/seller/**: the services know who works for a shop, the login does not
                        .anyExchange()
                        .authenticated())
                .build();
    }

    @Bean
    public ReactiveOAuth2AccessTokenResponseClient<OAuth2AuthorizationCodeGrantRequest> loginTokens(
            WebClient keycloakClient) {
        WebClientReactiveAuthorizationCodeTokenResponseClient tokens =
                new WebClientReactiveAuthorizationCodeTokenResponseClient();
        tokens.setWebClient(keycloakClient);
        return tokens;
    }

    /** A token is valid for minutes only, so this goes on as long as somebody is logged in. */
    @Bean
    public ReactiveOAuth2AccessTokenResponseClient<OAuth2RefreshTokenGrantRequest> laterTokens(
            WebClient keycloakClient) {
        WebClientReactiveRefreshTokenTokenResponseClient tokens =
                new WebClientReactiveRefreshTokenTokenResponseClient();
        tokens.setWebClient(keycloakClient);
        return tokens;
    }

    /**
     * With new tokens comes a new user in the session. Spring Security would make it without the roles of the shop, and
     * a customer could then no longer open the cart.
     */
    @Bean
    public RefreshTokenReactiveOAuth2AuthorizedClientProvider longerLogins(
            ReactiveOAuth2AccessTokenResponseClient<OAuth2RefreshTokenGrantRequest> laterTokens,
            ReactiveJwtDecoderFactory<ClientRegistration> loginDecoders,
            ReactiveOAuth2UserService<OidcUserRequest, OidcUser> oidcUserService) {
        RefreshOidcUserReactiveOAuth2AuthorizationSuccessHandler newUser =
                new RefreshOidcUserReactiveOAuth2AuthorizationSuccessHandler();
        newUser.setJwtDecoderFactory(loginDecoders);
        newUser.setUserService(oidcUserService);
        RefreshTokenReactiveOAuth2AuthorizedClientProvider provider =
                new RefreshTokenReactiveOAuth2AuthorizedClientProvider();
        provider.setAccessTokenResponseClient(laterTokens);
        provider.setAuthorizationSuccessHandler(newUser);
        return provider;
    }

    /** Checks the same as the one of Spring Security, which has its own client and reads the keys for every login. */
    @Bean
    public ReactiveJwtDecoderFactory<ClientRegistration> loginDecoders(WebClient keycloakClient) {
        Map<String, ReactiveJwtDecoder> decoders = new ConcurrentHashMap<>();
        return registration -> decoders.computeIfAbsent(registration.getRegistrationId(), id -> {
            NimbusReactiveJwtDecoder decoder = NimbusReactiveJwtDecoder.withJwkSetUri(
                            registration.getProviderDetails().getJwkSetUri())
                    .webClient(keycloakClient)
                    .build();
            decoder.setJwtValidator(JwtValidators.createDefaultWithValidators(new OidcIdTokenValidator(registration)));
            decoder.setClaimSetConverter(
                    new ClaimTypeConverter(ReactiveOidcIdTokenDecoderFactory.createDefaultClaimTypeConverters()));
            return decoder;
        });
    }

    @Bean
    public ReactiveOAuth2UserService<OidcUserRequest, OidcUser> oidcUserService(WebClient keycloakClient) {
        DefaultReactiveOAuth2UserService details = new DefaultReactiveOAuth2UserService();
        details.setWebClient(keycloakClient);
        OidcReactiveOAuth2UserService delegate = new OidcReactiveOAuth2UserService();
        delegate.setOauth2UserService(details);
        return userRequest -> delegate.loadUser(userRequest).map(oidcUser -> {
            Set<GrantedAuthority> mappedAuthorities = new HashSet<>(oidcUser.getAuthorities());
            mappedAuthorities.addAll(extractRealmRoleAuthorities(oidcUser.getClaims()));
            return new DefaultOidcUser(
                    mappedAuthorities, oidcUser.getIdToken(), oidcUser.getUserInfo(), "preferred_username");
        });
    }

    /**
     * Keeps the tokens in the session, which is in Redis. A user then stays logged in when a gateway restarts or
     * when another one answers.
     */
    @Bean
    public ServerOAuth2AuthorizedClientRepository authorizedClientRepository() {
        return new WebSessionServerOAuth2AuthorizedClientRepository();
    }

    @Bean
    public WebSessionIdResolver webSessionIdResolver(@Value("${app.session.cookie-secure:true}") boolean cookieSecure) {
        CookieWebSessionIdResolver resolver = new CookieWebSessionIdResolver();
        resolver.setCookieName("APIRAT_SESSION");
        resolver.setCookieMaxAge(Duration.ofHours(8));
        resolver.addCookieInitializer(
                builder -> builder.path("/").httpOnly(true).secure(cookieSecure).sameSite("Lax"));
        return resolver;
    }

    private ServerOAuth2AuthorizationRequestResolver buildPkceAuthorizationRequestResolver(
            ReactiveClientRegistrationRepository repository) {
        DefaultServerOAuth2AuthorizationRequestResolver resolver =
                new DefaultServerOAuth2AuthorizationRequestResolver(repository);
        resolver.setAuthorizationRequestCustomizer(OAuth2AuthorizationRequestCustomizers.withPkce());
        return resolver;
    }

    public static Set<GrantedAuthority> extractRealmRoleAuthorities(Map<String, Object> claims) {
        Set<GrantedAuthority> authorities = new HashSet<>();
        Object realmAccessObj = claims.get("realm_access");
        if (realmAccessObj instanceof Map<?, ?> realmAccess) {
            Object rolesObj = realmAccess.get("roles");
            if (rolesObj instanceof Collection<?> roles) {
                for (Object role : roles) {
                    if (role instanceof String roleName) {
                        for (ShopRole shopRole : ShopRole.values()) {
                            if (shopRole.name().equals(roleName)) {
                                authorities.add(new SimpleGrantedAuthority(shopRole.asAuthority()));
                            }
                        }
                    }
                }
            }
        }
        return authorities;
    }
}
