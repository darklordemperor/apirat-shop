package com.apirat.shop.support.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;

class CircuitBreakerInterceptorTest {

    private final AtomicInteger asked = new AtomicInteger();
    private volatile int status = 200;
    private HttpServer service;
    private RestClient client;

    @BeforeEach
    void start() throws Exception {
        service = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        service.createContext("/", exchange -> {
            asked.incrementAndGet();
            exchange.sendResponseHeaders(status, -1);
            exchange.close();
        });
        service.start();
        client = RestClient.builder().baseUrl("http://localhost:" + service.getAddress().getPort())
                .requestInterceptor(new CircuitBreakerInterceptor("service", Duration.ofMillis(200))).build();
    }

    @AfterEach
    void stop() {
        service.stop(0);
    }

    @Test
    void doesNotAskAServiceThatFailsUntilAPauseIsOver() throws Exception {
        status = 503;
        for (int i = 0; i < 10; i++) {
            assertThrows(HttpServerErrorException.class, this::ask);
        }
        assertThrows(ResourceAccessException.class, this::ask);
        assertEquals(10, asked.get());

        status = 200;
        Thread.sleep(300);
        for (int i = 0; i < 5; i++) {
            ask();
        }
        assertEquals(15, asked.get());
    }

    @Test
    void refusedRequestsAreNoReasonToStop() {
        status = 404;
        for (int i = 0; i < 20; i++) {
            assertThrows(HttpClientErrorException.class, this::ask);
        }
        assertEquals(20, asked.get());
    }

    private void ask() {
        client.get().uri("/").retrieve().toBodilessEntity();
    }
}
