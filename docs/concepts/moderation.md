# What happens to orders when a seller is blocked?

[README](../../README.md#learning-guides) · [Walkthrough](../concepts.md#guide-index) · Boundaries and access

An administrator records a decision. Other services need that news to hide goods and stop unshipped sales.

```mermaid
flowchart TD
    A["Block and audit"] --> B["User event"]
    B --> C["Local seller state and cancellation"]
```

## How it works

[ModerateUserUseCase.java · L76–88](../../services/user-service/src/main/java/com/apirat/shop/user/application/usecase/ModerateUserUseCase.java#L76-L88)

```java
if (user.blocked() != blocked) {
    Instant now = Instant.now(clock);
    result = users.updateBlocked(userId, blocked, now);
    actions.append(
            admin,
            blocked ? "USER_BLOCKED" : "USER_UNBLOCKED",
            new Target(userId, user.username()),
            reason,
            now);
    outbox.append(
            UserBlockedEvent.TOPIC,
            "user",
            userId.toString(),
```

The user change records an audit entry and queues an event. Order service stores the seller state with an update time for cancellation work. Catalog handles visibility separately.

[OrderLifecycleUseCase.java · L242–249](../../services/order-service/src/main/java/com/apirat/shop/order/application/usecase/OrderLifecycleUseCase.java#L242-L249)

```java
public void onUserBlocked(UUID eventId, UserBlockedEvent event) {
    transactions.inTransaction(() -> {
        if (processedEvents.markProcessed(eventId, UserBlockedEvent.TOPIC, Instant.now(clock))) {
            blockedSellers.save(event.keycloakSub(), event.blocked(), event.updatedAt());
        }
        return null;
    });
}
```

## Failure and limits

Existing shipments and pending purchases need different treatment. A committed block can precede cancellation and refund. Inspect the event backlog and order state separately.

## How to check

Find cancelOfBlockedSellers in both checkout and order use cases. Compare the whole unpaid checkout with individual paid orders.

Related · [When does an approved seller get a shop?](seller-approval.md)

---

Previous · [Can someone pack parcels without seeing sales?](staff.md) · Next · [Why must a customer settle open business before leaving?](account-deletion.md)
