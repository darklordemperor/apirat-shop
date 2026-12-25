# Where does the payment clock come from?

[README](../../README.md#learning-guides) · [Walkthrough](../concepts.md#guide-index) · Boundaries and access

A customer sees a deadline even when their laptop clock is wrong. Spring creates the server objects and passes their dependencies into constructors.

```mermaid
flowchart TD
    A["Spring settings"] --> B["Clock and windows"]
    B --> C["CheckoutUseCase"]
```

## How it works

[OrderUseCaseConfiguration.java · L101–122](../../services/order-service/src/main/java/com/apirat/shop/order/infrastructure/config/OrderUseCaseConfiguration.java#L101-L122)

```java
    ProcessedEvents processedEvents,
    EventOutbox outbox,
    CheckoutMetrics metrics,
    TransactionRunner transactions,
    Clock clock,
    @Value("${app.checkout.payment-window}") Duration paymentWindow,
    @Value("${app.checkout.stock-window}") Duration stockWindow) {
return new CheckoutUseCase(
        checkouts,
        blockedSellers,
        carts,
        pricing,
        coupons,
        saleClaims,
        points,
        processedEvents,
        outbox,
        metrics,
        transactions,
        clock,
        paymentWindow,
        stockWindow);
```

The configuration connects repository interfaces, the transaction runner and two separate durations to one use case. A UTC clock gives it an instant independent of the browser.

[OrderSecurityConfiguration.java · L31–34](../../services/order-service/src/main/java/com/apirat/shop/order/infrastructure/config/OrderSecurityConfiguration.java#L31-L34)

```java
@Bean
public Clock systemClock() {
    return Clock.systemUTC();
}
```

## Failure and limits

Changing the browser countdown cannot extend a reservation. Changing the bean affects all callers using it, including scheduled work.

## How to check

Compare the two property names with order-service application.yml. Expect 15 minutes to pay and 5 minutes to hear back about stock.

Related · [Who decides whether a checkout is valid?](service-layers.md)

---

Previous · [How does checkout get live prices without a shared database?](internal-http.md) · Next · [Why can a visitor open a product but not an internal lookup?](routing.md)
