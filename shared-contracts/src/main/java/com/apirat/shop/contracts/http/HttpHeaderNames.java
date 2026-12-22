package com.apirat.shop.contracts.http;

/**
 * Standard HTTP headers propagated across gateway and downstream microservices.
 */
public final class HttpHeaderNames {

    public static final String X_REQUEST_ID = "X-Request-Id";
    public static final String IDEMPOTENCY_KEY = "Idempotency-Key";

    private HttpHeaderNames() {
    }
}
