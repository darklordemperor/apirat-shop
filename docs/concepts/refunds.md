# Why is a cancelled order still waiting for a refund?

[README](../../README.md#learning-guides) · [Walkthrough](../concepts.md#guide-index) · Order and payment

The order decision and the payment reversal happen in different services. A refund can fail after cancellation has committed.

```mermaid
flowchart TD
    A["Cancellation event"] --> B["Payment refund attempt"]
    B --> C["Retry due failures"]
```

## How it works

[RefundOrderUseCase.java · L119–131](../../services/mock-payment-service/src/main/java/com/apirat/shop/payment/application/usecase/RefundOrderUseCase.java#L119-L131)

```java
return transactions.inTransaction(() -> {
    Payment payment = payments.lockByRefundedOrder(orderId)
            .filter(found -> found.customerKeycloakSub().equals(customerKeycloakSub))
            .orElseThrow(() -> new ResourceNotFoundException("Refund not found"));
    Refund refund = refunds.findByOrder(orderId).orElseThrow();
    Optional<SimulatedOutcome> previous = refunds.findAttempt(refund.id(), idempotencyKey);
    if (previous.isPresent()) {
        if (previous.get() != outcome) {
            throw new BusinessConflictException(
                    "key-reused", "Idempotency-Key was already used for a different request");
        }
        return refund;
    }
```

Manual retries check ownership and prior attempt keys. Scheduled retries select due orders in batches of up to 50 and recheck eligibility in separate transactions.

[RefundOrderUseCase.java · L138–156](../../services/mock-payment-service/src/main/java/com/apirat/shop/payment/application/usecase/RefundOrderUseCase.java#L138-L156)

```java
public int retryDue(SimulatedOutcome outcome) {
    int retried = 0;
    for (UUID orderId : refunds.findOrdersToRetry(Instant.now(clock), RETRY_BATCH)) {
        if (transactions.inTransaction(() -> retryIfDue(orderId, outcome))) {
            retried++;
        }
    }
    return retried;
}

private boolean retryIfDue(UUID orderId, SimulatedOutcome outcome) {
    Payment payment = payments.lockByRefundedOrder(orderId).orElseThrow();
    Refund refund = refunds.findByOrder(orderId).orElseThrow();
    Instant now = Instant.now(clock);
    // The customer or another instance may have been faster
    if (refund.nextRetryAt() == null || refund.nextRetryAt().isAfter(now)) {
        return false;
    }
    Refund attempted = refund.retryAutomatically(outcome, now);
```

## Failure and limits

A retry key with a changed outcome conflicts. A failed attempt can leave payment and order views temporarily different. Check refund status before considering another action.

## How to check

Compare retryIfDue with onRefundStatusChanged in OrderLifecycleUseCase. Identify which service owns retry timing and which records the result.

Related · [Does a delivered scan pay the seller?](parcels.md)

---

Previous · [What if the customer keeps half the order?](returns.md) · Next · [When does a seller receive earnings?](settlement.md)
