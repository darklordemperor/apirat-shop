package com.apirat.shop.gateway.web;

import com.apirat.shop.gateway.web.BrowserReport.Failure;
import com.apirat.shop.gateway.web.BrowserReport.Vital;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.DistributionSummary;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.time.Duration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.cloud.gateway.filter.ratelimit.KeyResolver;
import org.springframework.cloud.gateway.filter.ratelimit.RedisRateLimiter;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

/** Errors and speed as customers see them. Nothing in it says who they are. */
@RestController
public class BrowserReportController {

    private static final Logger LOGGER = LoggerFactory.getLogger(BrowserReportController.class);

    private final MeterRegistry meters;
    private final RedisRateLimiter limiter;
    private final KeyResolver userKey;
    private final KeyResolver visitorKey;

    public BrowserReportController(
            MeterRegistry meters,
            @Qualifier("browserReportRateLimiter") RedisRateLimiter limiter,
            @Qualifier("userKeyResolver") KeyResolver userKey,
            @Qualifier("visitorKeyResolver") KeyResolver visitorKey) {
        this.meters = meters;
        this.limiter = limiter;
        this.userKey = userKey;
        this.visitorKey = visitorKey;
    }

    @PostMapping("/api/v1/browser-reports")
    public Mono<ResponseEntity<Void>> report(@RequestBody BrowserReport report, ServerWebExchange exchange) {
        return userKey.resolve(exchange)
                .switchIfEmpty(visitorKey.resolve(exchange))
                .defaultIfEmpty("unknown")
                .flatMap(key -> limiter.isAllowed("browser-reports", key))
                .map(answer -> {
                    if (!answer.isAllowed()) {
                        return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                                .build();
                    }
                    report.vitals().forEach(vital -> record(report.page(), vital));
                    report.failures().forEach(this::record);
                    return ResponseEntity.noContent().build();
                });
    }

    private void record(String page, Vital vital) {
        if (BrowserReport.LAYOUT_SHIFT.equals(vital.name())) {
            DistributionSummary.builder("apirat.browser.layout.shift")
                    .description("How much a page moved while somebody used it; up to 0.1 is good")
                    .tag("page", page)
                    .serviceLevelObjectives(0.05, 0.1, 0.25, 0.5)
                    .register(meters)
                    .record(vital.value());
            return;
        }
        Timer.builder("apirat.browser.vital")
                .description(
                        "How long customers wait: LCP and FCP for a page, TTFB for its first byte, INP for a click")
                .tag("page", page)
                .tag("name", vital.name())
                .serviceLevelObjectives(
                        Duration.ofMillis(100),
                        Duration.ofMillis(200),
                        Duration.ofMillis(500),
                        Duration.ofMillis(800),
                        Duration.ofMillis(1800),
                        Duration.ofMillis(2500),
                        Duration.ofSeconds(4),
                        Duration.ofSeconds(10))
                .register(meters)
                .record(Duration.ofNanos(Math.round(vital.value() * 1_000_000)));
    }

    private void record(Failure failure) {
        Counter.builder("apirat.browser.errors")
                .description("Errors of scripts in the browsers of customers")
                .tag("page", failure.page())
                .register(meters)
                .increment();
        LOGGER.warn("Browser error on {}: {} | {}", failure.page(), failure.message(), failure.stack());
    }
}
