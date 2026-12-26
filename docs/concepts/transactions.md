# What survives a failed placement?

[README](../../README.md#learning-guides) · [Walkthrough](../concepts.md#guide-index) · Persistence and events

An order without its coupon use or outgoing event would disagree with other services. A transaction groups writes in one database so they commit together.

```mermaid
flowchart TD
    A["Local transaction"] --> B["Checkout and outbox"]
    B --> C["Commit together"]
```

## How it works

[SpringTransactionRunner.java · L16–20](../../service-support/src/main/java/com/apirat/shop/support/persistence/SpringTransactionRunner.java#L16-L20)

```java
    @Override
    public <T> T inTransaction(Supplier<T> work) {
        return transactionTemplate.execute(status -> work.get());
    }
}
```

Spring executes a supplied unit of work. On a winning insert the use case takes sale claims, redeems coupons, takes points and appends the status event inside that boundary.

[CheckoutUseCase.java · L229–238](../../services/order-service/src/main/java/com/apirat/shop/order/application/usecase/CheckoutUseCase.java#L229-L238)

```java
boolean inserted = transactions.inTransaction(() -> {
    boolean stored = checkouts.insert(checkout, idempotencyKey, fingerprint);
    if (stored) {
        saleClaims.take(checkout, shops);
        pricing.redeem(checkout, choice);
        points.take(checkout);
        publish(checkout, checkout.createdAt());
    }
    return stored;
});
```

## Failure and limits

An escaping runtime exception rolls back those local changes. Earlier catalog reads and later stock decisions sit outside that transaction. An external send cannot be rolled back by JDBC.

## How to check

Follow publish to JdbcEventOutbox. Check the call to append before the transaction returns and compare a losing insert that skips all four steps.

Related · [Why does an old receipt keep the original product name?](snapshots.md)

---

Previous · [Does showing fifty orders need fifty item queries?](order-pages.md) · Next · [What if Kafka stops after an order is saved?](outbox.md)
