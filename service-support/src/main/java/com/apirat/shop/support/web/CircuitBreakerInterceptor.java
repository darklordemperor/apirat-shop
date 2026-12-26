package com.apirat.shop.support.web;

import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import java.io.IOException;
import java.net.ConnectException;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.URI;
import java.net.http.HttpConnectTimeoutException;
import java.time.Duration;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpRequest;
import org.springframework.http.client.ClientHttpRequestExecution;
import org.springframework.http.client.ClientHttpRequestInterceptor;
import org.springframework.http.client.ClientHttpResponse;
import org.springframework.http.client.support.HttpRequestWrapper;
import org.springframework.web.util.UriComponentsBuilder;

/**
 * Stops asking a service that does not answer. Otherwise every request would wait for it, and the ones that wait take
 * the threads and connections of all others. After a few seconds some requests find out whether it is back.
 *
 * <p>A request that could not even connect is sent again: the service may run twice, and only one of them is gone.
 */
public class CircuitBreakerInterceptor implements ClientHttpRequestInterceptor {

    private static final Logger log = LoggerFactory.getLogger(CircuitBreakerInterceptor.class);

    private final CircuitBreaker breaker;

    public CircuitBreakerInterceptor(String service) {
        this(service, Duration.ofSeconds(5));
    }

    CircuitBreakerInterceptor(String service, Duration pause) {
        breaker = CircuitBreaker.of(
                service,
                CircuitBreakerConfig.custom()
                        .slidingWindowSize(20)
                        .minimumNumberOfCalls(10)
                        .failureRateThreshold(50)
                        .slowCallDurationThreshold(Duration.ofMillis(1_500))
                        .slowCallRateThreshold(80)
                        .waitDurationInOpenState(pause)
                        .permittedNumberOfCallsInHalfOpenState(3)
                        .automaticTransitionFromOpenToHalfOpenEnabled(false)
                        .build());
        breaker.getEventPublisher()
                .onStateTransition(event -> log.warn("Calls to {}: {}", service, event.getStateTransition()));
    }

    @Override
    public ClientHttpResponse intercept(HttpRequest request, byte[] body, ClientHttpRequestExecution execution)
            throws IOException {
        if (!breaker.tryAcquirePermission()) {
            // Callers handle it like a connection that failed
            throw new IOException(breaker.getName() + " did not answer lately and is not asked for a moment");
        }
        long start = System.nanoTime();
        try {
            ClientHttpResponse response = connectAndExecute(request, body, execution);
            if (response.getStatusCode().is5xxServerError()) {
                breaker.onError(
                        System.nanoTime() - start,
                        TimeUnit.NANOSECONDS,
                        new IOException("Status " + response.getStatusCode()));
            } else {
                breaker.onSuccess(System.nanoTime() - start, TimeUnit.NANOSECONDS);
            }
            return response;
        } catch (IOException | RuntimeException ex) {
            breaker.onError(System.nanoTime() - start, TimeUnit.NANOSECONDS, ex);
            throw ex;
        }
    }

    private static ClientHttpResponse connectAndExecute(
            HttpRequest request, byte[] body, ClientHttpRequestExecution execution) throws IOException {
        try {
            return execution.execute(request, body);
        } catch (ConnectException | HttpConnectTimeoutException first) {
            // Nobody has seen the request, so sending it again is safe for every method
            for (InetAddress address : InetAddress.getAllByName(request.getURI().getHost())) {
                try {
                    return execution.execute(new RequestTo(address, request), body);
                } catch (ConnectException | HttpConnectTimeoutException next) {
                    first.addSuppressed(next);
                }
            }
            throw first;
        }
    }

    /** The same request to one address of the service. Java itself tries only the first one. */
    private static final class RequestTo extends HttpRequestWrapper {

        private final URI uri;

        RequestTo(InetAddress address, HttpRequest request) {
            super(request);
            uri = UriComponentsBuilder.fromUri(request.getURI())
                    .host(literal(address))
                    .build(true)
                    .toUri();
        }

        private static String literal(InetAddress address) {
            String text = address.getHostAddress();
            return address instanceof Inet6Address ? "[" + text.replaceFirst("%.*", "") + "]" : text;
        }

        @Override
        public URI getURI() {
            return uri;
        }
    }
}
