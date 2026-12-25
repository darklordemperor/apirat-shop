package com.apirat.shop.gateway.filter;

import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import io.github.resilience4j.reactor.circuitbreaker.operator.CircuitBreakerOperator;
import java.io.IOException;
import java.net.ConnectException;
import java.net.NoRouteToHostException;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.cloud.gateway.route.Route;
import org.springframework.cloud.gateway.support.ServerWebExchangeUtils;
import org.springframework.core.Ordered;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;
import reactor.util.retry.Retry;

/**
 * Answers at once for a service that does not, instead of letting everybody wait for it. An answer of the service, also
 * one about an error of its own, shows that it is there.
 */
@Component
public class CircuitBreakerFilter implements GlobalFilter, Ordered {

    private static final Logger log = LoggerFactory.getLogger(CircuitBreakerFilter.class);
    private static final int MAX_RETRIES = 2;
    private static final CircuitBreakerConfig CONFIG = CircuitBreakerConfig.custom()
            .slidingWindowSize(20)
            .minimumNumberOfCalls(10)
            .failureRateThreshold(50)
            .waitDurationInOpenState(Duration.ofSeconds(5))
            .permittedNumberOfCallsInHalfOpenState(3)
            .build();

    private final Map<String, CircuitBreaker> breakers = new ConcurrentHashMap<>();

    /** Right before the request leaves. */
    @Override
    public int getOrder() {
        return Ordered.LOWEST_PRECEDENCE - 10;
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        Route route = exchange.getRequiredAttribute(ServerWebExchangeUtils.GATEWAY_ROUTE_ATTR);
        // Two routes can lead to the same service
        CircuitBreaker breaker = breakers.computeIfAbsent(route.getUri().toString(), CircuitBreakerFilter::create);
        return chain.filter(exchange)
                .retryWhen(Retry.max(MAX_RETRIES)
                        .filter(ex -> canBeSentAgain(ex, exchange))
                        .doBeforeRetry(signal -> ServerWebExchangeUtils.reset(exchange))
                        .onRetryExhaustedThrow((spec, signal) -> signal.failure()))
                .transformDeferred(CircuitBreakerOperator.of(breaker))
                .onErrorMap(
                        ex -> ex instanceof IOException || ex instanceof CallNotPermittedException,
                        ex -> new ResponseStatusException(
                                HttpStatus.SERVICE_UNAVAILABLE, "The service does not answer", ex));
    }

    /**
     * A service may run twice, and the next attempt goes to the other one. Without a connection nobody has seen the
     * request; when the connection broke, only reading again is safe.
     */
    private static boolean canBeSentAgain(Throwable ex, ServerWebExchange exchange) {
        return !exchange.getResponse().isCommitted()
                && (ex instanceof ConnectException
                        || ex instanceof NoRouteToHostException
                        || ex instanceof IOException && exchange.getRequest().getMethod() == HttpMethod.GET);
    }

    private static CircuitBreaker create(String service) {
        CircuitBreaker breaker = CircuitBreaker.of(service, CONFIG);
        breaker.getEventPublisher()
                .onStateTransition(event -> log.warn("Requests to {}: {}", service, event.getStateTransition()));
        return breaker;
    }
}
