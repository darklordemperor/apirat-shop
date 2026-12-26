package com.apirat.shop.gateway.filter;

import com.apirat.shop.contracts.http.HttpHeaderNames;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Mono;

/**
 * Ensures every incoming request and outgoing response carries a safe X-Request-Id header
 * for cross-service tracing.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class RequestIdWebFilter implements WebFilter {

    private static final Logger log = LoggerFactory.getLogger(RequestIdWebFilter.class);
    private static final Duration SLOW = Duration.ofSeconds(2);
    private static final Pattern SAFE_REQUEST_ID = Pattern.compile("^[A-Za-z0-9._-]{8,128}$");

    /** Without the query, where people type names and addresses. */
    private static void logFailedOrSlow(
            ServerHttpRequest request, HttpStatusCode status, String requestId, Instant start) {
        Duration duration = Duration.between(start, Instant.now());
        if (status != null && status.is5xxServerError() || duration.compareTo(SLOW) > 0) {
            try (var ignored = MDC.putCloseable("requestId", requestId)) {
                log.warn(
                        "{} {} answered {} after {} ms",
                        request.getMethod(),
                        request.getURI().getRawPath(),
                        status == null ? 200 : status.value(),
                        duration.toMillis());
            }
        }
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
        String incoming = exchange.getRequest().getHeaders().getFirst(HttpHeaderNames.X_REQUEST_ID);
        String requestId =
                (incoming != null && SAFE_REQUEST_ID.matcher(incoming).matches())
                        ? incoming
                        : UUID.randomUUID().toString();

        ServerHttpRequest mutatedRequest = exchange.getRequest()
                .mutate()
                .headers(headers -> headers.set(HttpHeaderNames.X_REQUEST_ID, requestId))
                .build();

        exchange.getResponse().getHeaders().set(HttpHeaderNames.X_REQUEST_ID, requestId);
        Instant start = Instant.now();
        exchange.getResponse()
                .beforeCommit(() -> Mono.fromRunnable(() ->
                        logFailedOrSlow(mutatedRequest, exchange.getResponse().getStatusCode(), requestId, start)));
        return chain.filter(exchange.mutate().request(mutatedRequest).build());
    }
}
