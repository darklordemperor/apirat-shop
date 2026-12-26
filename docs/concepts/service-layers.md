# Who decides whether a checkout is valid?

[README](../../README.md#learning-guides) · [Walkthrough](../concepts.md#guide-index) · Boundaries and access

The shopper sends a form. The controller translates it, the application coordinates the sale and the domain carries the rules. A port describes what the application needs from storage.

```mermaid
flowchart TD
    A["Form to command"] --> B["Checkout use case"]
    B --> C["Domain rules"]
```

## How it works

[CheckoutController.java · L68–75](../../services/order-service/src/main/java/com/apirat/shop/order/presentation/CheckoutController.java#L68-L75)

```java
@PostMapping("/api/v1/checkout")
@ResponseStatus(HttpStatus.ACCEPTED)
public CheckoutResponse placeCheckout(
        @AuthenticationPrincipal Jwt jwt,
        @RequestHeader(HttpHeaderNames.IDEMPOTENCY_KEY) @Size(min = 8, max = 128) String idempotencyKey,
        @Valid @RequestBody CheckoutRequest request) {
    return CheckoutResponse.from(checkouts.place(jwt.getSubject(), idempotencyKey, request.toCommand()));
}
```

The JWT supplies the customer identity. The controller delegates through a command. ArchUnit checks compiled dependencies so a pricing rule cannot quietly acquire a Spring dependency.

[CleanArchitectureTest.java · L23–36](../../services/order-service/src/test/java/com/apirat/shop/order/CleanArchitectureTest.java#L23-L36)

```java
void domainMustRemainPureJava() {
    noClasses()
            .that()
            .resideInAPackage("..domain..")
            .should()
            .dependOnClassesThat()
            .resideInAnyPackage(
                    "org.springframework..",
                    "jakarta..",
                    "..application..",
                    "..infrastructure..",
                    "..presentation..")
            .allowEmptyShould(true)
            .check(importedClasses);
```

## Failure and limits

A passing package rule cannot detect a wrong price. Use the money tests for arithmetic and check the gateway separately because it routes requests.

## How to check

Inspect the domain and application rules in CleanArchitectureTest and compare the banned packages. Only the domain rule also excludes application.

Related · [What survives a failed placement?](transactions.md)

---

Previous · [Walkthrough](../concepts.md) · Next · [How does checkout get live prices without a shared database?](internal-http.md)
