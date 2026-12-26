# Will the gateway repeat a failed purchase?

[README](../../README.md#learning-guides) · [Walkthrough](../concepts.md#guide-index) · Delivery and diagnosis

A circuit breaker stops sending calls briefly when a destination is failing. A separate retry rule decides whether the current request can safely be sent again.

```mermaid
flowchart TD
    A["Downstream failure"] --> B["Check method and commitment"]
    B --> C["Retry eligible call or fail"]
```

## How it works

[CircuitBreakerFilter.java · L56–67](../../services/api-gateway/src/main/java/com/apirat/shop/gateway/filter/CircuitBreakerFilter.java#L56-L67)

```java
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
```

Gateway breakers are keyed by destination. At most two retries are allowed before response commitment for connection or route failures. A more general I/O failure requires GET.

[CircuitBreakerFilter.java · L74–79](../../services/api-gateway/src/main/java/com/apirat/shop/gateway/filter/CircuitBreakerFilter.java#L74-L79)

```java
private static boolean canBeSentAgain(Throwable ex, ServerWebExchange exchange) {
    return !exchange.getResponse().isCommitted()
            && (ex instanceof ConnectException
                    || ex instanceof NoRouteToHostException
                    || ex instanceof IOException && exchange.getRequest().getMethod() == HttpMethod.GET);
}
```

## Failure and limits

An open circuit or mapped I/O failure can surface as 503. An interrupted write can still have committed. Check the original checkout key. Internal REST clients have their own breaker.

## How to check

Compare [CircuitBreakerFilterTest](../../services/api-gateway/src/test/java/com/apirat/shop/gateway/CircuitBreakerFilterTest.java) and [CircuitBreakerInterceptorTest](../../service-support/src/test/java/com/apirat/shop/support/web/CircuitBreakerInterceptorTest.java). Check that the internal client counts server errors separately from ordinary client refusals.

Related · [Can a closed tab still show a message?](web-push.md)

---

Previous · [How does an API conflict become a readable message?](errors.md) · Next · [How can one order be followed across Kafka?](tracing.md)
