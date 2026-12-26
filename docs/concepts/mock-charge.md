# What does a simulated timeout mean?

[README](../../README.md#learning-guides) · [Walkthrough](../concepts.md#guide-index) · Order and payment

An undecided payment and a declined payment give different results. The simulator can intentionally leave a payment processing.

```mermaid
flowchart TD
    A["Lock owned payment"] --> B["Record simulated attempt"]
    B --> C["Decision unless timed out"]
```

## How it works

[ProcessPaymentUseCase.java · L98–106](../../services/mock-payment-service/src/main/java/com/apirat/shop/payment/application/usecase/ProcessPaymentUseCase.java#L98-L106)

```java
    String customerKeycloakSub, UUID checkoutId, String idempotencyKey, SimulatedOutcome outcome) {
return transactions.inTransaction(() -> {
    Payment payment = requireOwned(payments.lockByCheckout(checkoutId), customerKeycloakSub);
    Optional<SimulatedOutcome> previous = payments.findAttempt(payment.id(), idempotencyKey);
    if (previous.isPresent()) {
        if (previous.get() != outcome || payment.fromWallet()) {
            throw new BusinessConflictException(
                    "key-reused", "Idempotency-Key was already used for a different request");
        }
```

The service locks the owned payment and checks prior attempts. It records the attempt but sends no decision for TIMEOUT. FAILURE sends a negative decision and SUCCESS sends a positive one.

[ProcessPaymentUseCase.java · L110–117](../../services/mock-payment-service/src/main/java/com/apirat/shop/payment/application/usecase/ProcessPaymentUseCase.java#L110-L117)

```java
Instant now = Instant.now(clock);
Payment charged = payment.charge(outcome, now);
payments.insertAttempt(payment.id(), idempotencyKey, outcome, now);
payments.updateStatus(charged, now);
if (outcome != SimulatedOutcome.TIMEOUT) {
    announceDecision(payment, outcome == SimulatedOutcome.SUCCESS, now);
}
return charged;
```

## Failure and limits

An identical key returns the existing payment. A new attempt needs a new key while the payment window is open. Late success cannot reopen a cancelled checkout.

## How to check

Read [MockPaymentServiceIntegrationTest](../../services/mock-payment-service/src/test/java/com/apirat/shop/payment/MockPaymentServiceIntegrationTest.java) and Payment.charge. Check the permitted starting states and expiration guard before comparing simulated outcomes.

Related · [When does an unfinished purchase disappear?](expiry.md)

---

Previous · [When is a purchase paid if the courier takes the money?](cash-on-delivery.md) · Next · [When does an unfinished purchase disappear?](expiry.md)
