package com.apirat.shop.gateway.config;

import io.micrometer.core.instrument.config.MeterFilter;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.security.Principal;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.gateway.filter.ratelimit.KeyResolver;
import org.springframework.cloud.gateway.filter.ratelimit.RedisRateLimiter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

/**
 * Counts requests in Redis, so several gateways share one limit. Signed-in users are counted by name wherever they are,
 * all others by address. application.yml puts both filters on every route; without an answer from Redis they let
 * requests through.
 */
@Configuration
public class GatewayRateLimitConfiguration {

    @Bean
    @Primary
    public RedisRateLimiter userRateLimiter(
            @Value("${app.rate-limit.user.per-second}") int perSecond,
            @Value("${app.rate-limit.user.burst}") int burst) {
        return new RedisRateLimiter(perSecond, burst);
    }

    @Bean
    public RedisRateLimiter visitorRateLimiter(
            @Value("${app.rate-limit.visitor.per-second}") int perSecond,
            @Value("${app.rate-limit.visitor.burst}") int burst) {
        return new RedisRateLimiter(perSecond, burst);
    }

    /** What browsers report about themselves: a page that fails again and again must not fill the log. */
    @Bean
    public RedisRateLimiter browserReportRateLimiter() {
        return new RedisRateLimiter(1, 20);
    }

    /** Somebody could make up names of pages; each would be a metric of its own. */
    @Bean
    public MeterFilter pagesInMetrics() {
        return MeterFilter.maximumAllowableTags("apirat.browser", "page", 80, MeterFilter.deny());
    }

    @Bean
    @Primary
    public KeyResolver userKeyResolver() {
        return exchange -> exchange.getPrincipal().map(Principal::getName).map(name -> "user:" + name);
    }

    /** Nothing for signed-in users, and nothing for this computer: that is the web server rendering a page. */
    @Bean
    public KeyResolver visitorKeyResolver() {
        return exchange -> exchange.getPrincipal()
                .hasElement()
                .flatMap(signedIn -> signedIn ? Mono.empty() : Mono.justOrEmpty(clientAddress(exchange)))
                .map(address -> "address:" + address);
    }

    /** The address that the web server reports in X-Forwarded-For; see server.ts of the frontend. */
    private static String clientAddress(ServerWebExchange exchange) {
        InetSocketAddress remote = exchange.getRequest().getRemoteAddress();
        if (remote == null) {
            return null;
        }
        InetAddress address = remote.getAddress();
        // An address from a header is not resolved
        String text = address == null ? remote.getHostString() : address.getHostAddress();
        return text.startsWith("127.") || text.equals("::1") || text.equals("0:0:0:0:0:0:0:1") ? null : text;
    }
}
