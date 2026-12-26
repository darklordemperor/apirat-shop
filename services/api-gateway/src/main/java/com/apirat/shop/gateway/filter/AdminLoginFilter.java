package com.apirat.shop.gateway.filter;

import com.apirat.shop.gateway.web.AdminLogin;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebSession;
import reactor.core.publisher.Mono;

/**
 * What the role alone does not give: an admin needs an authenticator app besides the password, and changes something only
 * soon after a login. Keycloak asks everybody who has such an app for its code, so having one is enough to know.
 */
@Component
public class AdminLoginFilter implements GlobalFilter, Ordered {

    private static final Logger log = LoggerFactory.getLogger(AdminLoginFilter.class);

    private static final String PATHS = "/api/v1/admin/";
    private static final String SECOND_FACTOR_SEEN = AdminLoginFilter.class.getName() + ".secondFactorSeen";
    private static final Duration ASK_AGAIN_AFTER = Duration.ofMinutes(10);

    private final WebClient userServiceClient;
    private final AdminLogin adminLogin;

    public AdminLoginFilter(WebClient userServiceClient, AdminLogin adminLogin) {
        this.userServiceClient = userServiceClient;
        this.adminLogin = adminLogin;
    }

    /** After the filter that adds the token, and before the circuit breaker, which only counts what a service did. */
    @Override
    public int getOrder() {
        return Ordered.LOWEST_PRECEDENCE - 20;
    }

    /** After a login, which may have been for taking the app away. */
    public static void forget(WebSession session) {
        session.getAttributes().remove(SECOND_FACTOR_SEEN);
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        if (!exchange.getRequest().getPath().value().startsWith(PATHS)) {
            return chain.filter(exchange);
        }
        return exchange.getSession()
                .flatMap(session -> hasSecondFactor(exchange, session))
                .flatMap(protectedLogin -> {
                    if (!protectedLogin) {
                        return refuse(exchange, "second-factor-required", "Admins need an authenticator app");
                    }
                    return exchange.<Authentication>getPrincipal()
                            .map(admin -> isReading(exchange) || isRecent(admin))
                            .defaultIfEmpty(false)
                            .flatMap(allowed -> allowed
                                    ? chain.filter(exchange)
                                    : refuse(exchange, "login-too-old", "Log in again before you change something"));
                });
    }

    private static boolean isReading(ServerWebExchange exchange) {
        return HttpMethod.GET.equals(exchange.getRequest().getMethod())
                || HttpMethod.HEAD.equals(exchange.getRequest().getMethod());
    }

    private boolean isRecent(Authentication admin) {
        Instant until = adminLogin.confirmedUntil(admin);
        return until != null && Instant.now().isBefore(until);
    }

    private Mono<Boolean> hasSecondFactor(ServerWebExchange exchange, WebSession session) {
        if (session.getAttribute(SECOND_FACTOR_SEEN) instanceof Instant seen
                && seen.isAfter(Instant.now().minus(ASK_AGAIN_AFTER))) {
            return Mono.just(true);
        }
        String token = exchange.getRequest().getHeaders().getFirst(HttpHeaders.AUTHORIZATION);
        return userServiceClient
                .get()
                .uri("/api/v1/users/me/authenticators")
                .headers(headers -> {
                    if (token != null) {
                        headers.set(HttpHeaders.AUTHORIZATION, token);
                    }
                })
                .retrieve()
                .bodyToFlux(Authenticator.class)
                .collectList()
                .map(AdminLoginFilter::hasApp)
                .doOnNext(protectedLogin -> {
                    if (protectedLogin) {
                        session.getAttributes().put(SECOND_FACTOR_SEEN, Instant.now());
                    }
                })
                .onErrorMap(ex -> {
                    log.warn("Nobody knows how an admin logs in", ex);
                    return new ResponseStatusException(
                            HttpStatus.SERVICE_UNAVAILABLE, "The login cannot be checked right now", ex);
                });
    }

    /** A passkey does not protect a login with the password, which stays possible. */
    private static boolean hasApp(List<Authenticator> authenticators) {
        return authenticators.stream().anyMatch(authenticator -> !authenticator.passkey());
    }

    /** The website finds its own text by the last part of the type, as with the errors of the services. */
    private static Mono<Void> refuse(ServerWebExchange exchange, String code, String detail) {
        var response = exchange.getResponse();
        response.setStatusCode(HttpStatus.FORBIDDEN);
        response.getHeaders().setContentType(MediaType.APPLICATION_PROBLEM_JSON);
        String body = """
                {"type":"https://apirat.local/errors/%s","title":"Forbidden","status":403,"detail":"%s"}""".formatted(code, detail);
        return response.writeWith(Mono.just(response.bufferFactory().wrap(body.getBytes(StandardCharsets.UTF_8))));
    }

    record Authenticator(boolean passkey) {}
}
