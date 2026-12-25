# How long does order news stay visible?

[README](../../README.md#learning-guides) · [Walkthrough](../concepts.md#guide-index) · Delivery and diagnosis

The user service turns eligible changes into inbox entries. The unread count is per person and an old entry can disappear without changing an order.

```mermaid
flowchart TD
    A["User notification"] --> B["Read or leave unread"]
    B --> C["Age-based cleanup"]
```

## How it works

[NotificationUseCase.java · L52–65](../../services/user-service/src/main/java/com/apirat/shop/user/application/usecase/NotificationUseCase.java#L52-L65)

```java
public NotificationPage list(String keycloakSub, int page, int size) {
    return notifications.find(keycloakSub, Math.max(0, page), Math.clamp(size, 1, 50));
}

public long countUnread(String keycloakSub) {
    return notifications.countUnread(keycloakSub);
}

public void markRead(String keycloakSub, Instant createdUntil) {
    notifications.markRead(keycloakSub, createdUntil, Instant.now(clock));
}

public int deleteOld() {
    return notifications.deleteCreatedBefore(Instant.now(clock).minus(KEEP));
```

The service reads by subject, marks messages read and calculates a cutoff from its clock. Scheduled deletion removes entries older than 90 days.

[NotificationCleanupJob.java · L20–28](../../services/user-service/src/main/java/com/apirat/shop/user/infrastructure/scheduling/NotificationCleanupJob.java#L20-L28)

```java
@Scheduled(
        initialDelayString = "${app.event-history.initial-delay:1m}",
        fixedDelayString = "${app.event-history.cleanup-interval:1h}")
public void deleteOld() {
    int deleted = notifications.deleteOld();
    if (deleted > 0) {
        log.info("Deleted {} old notifications", deleted);
    }
}
```

## Failure and limits

The inbox is temporary. A missed live signal or expired entry does not invalidate a receipt. Use order history to verify the sale.

## How to check

Inspect [NotificationIntegrationTest](../../services/user-service/src/test/java/com/apirat/shop/user/NotificationIntegrationTest.java) and the KEEP constant. Compare the unread count with a read entry and the cleanup cutoff.

Related · [How can an admin find a missing refund or stock movement?](books.md)

---

Previous · [How does an open tab hear about a reply?](live-updates.md) · Next · [Can someone opt out after an email was queued?](order-email.md)
